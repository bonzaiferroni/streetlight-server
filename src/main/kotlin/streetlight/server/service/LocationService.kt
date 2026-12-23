package streetlight.server.service

import io.github.oshai.kotlinlogging.Level
import kampfire.model.AccountType
import kampfire.model.CoreProblem
import kampfire.model.Ok
import kampfire.model.normalize
import kampfire.model.Outcome
import kampfire.model.Problem
import kampfire.model.toDataOr
import klutch.db.model.CallerId
import klutch.db.model.Identity
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.html
import kotlinx.html.p
import kotlinx.html.stream.createHTML
import streetlight.model.data.EditType
import streetlight.model.data.GatherEventStatus
import streetlight.model.data.ParseOutcome
import streetlight.model.data.Location
import streetlight.model.data.LocationEdit
import streetlight.model.data.LocationId
import streetlight.model.data.toEdit
import streetlight.model.ui.StarRoute
import streetlight.model.utils.expandAddress
import streetlight.server.service.createEditTask
import streetlight.server.service.readOrCreateCity
import streetlight.server.db.tables.LocationTable
import streetlight.server.model.DataScope
import streetlight.server.model.Email
import streetlight.server.utils.TimeZones
import streetlight.server.utils.starId
import streetlight.server.utils.toStarId

/**
 * Creates a location in its city when it names one, the city created when new, and logs the edit of a caller. The edit is sent for review
 * when it asks for one or the caller is a new scout, which a daemon never is. Fails when its image cannot be stored and [isImageRequired];
 * otherwise the location is created without the image.
 */
suspend fun DataScope.createLocation(
    callerId: CallerId?,
    edit: LocationEdit,
    isImageRequired: Boolean = true,
): Outcome<Location> = transaction {
    val cityId = edit.city?.let { readOrCreateCity(it, edit.state) ?: error("city not found: $it") }
    val preparedEdit = prepareLocation(callerId, edit, isImageRequired).toDataOr { return@transaction it }

    log("creating location: ${preparedEdit.label}")
    val location = dao.location.create(cityId, callerId, preparedEdit) ?: return@transaction CoreProblem.Something
    callerId ?: return@transaction Ok(location)
    val editLogId = dao.editLog.create(EditType.Create, location.toEdit(), location.locationId, callerId)
    val star = dao.star.readStar(callerId.toStarId()) ?: error("star not found")

    val isNewScout = star.scoutLevel == 0 && star.accountType != AccountType.Daemon
    if (preparedEdit.needsReview || isNewScout) {
        createEditTask(editLogId)
    }
    Ok(location)
}

/**
 * Updates a location in its city when it names one, the city created when new, and logs the edit of a caller. With
 * no caller, only a location without a host is updated; a caller updates one without a host or hosted by them, and
 * [isAdmin] any. Fails when its image cannot be stored and [isImageRequired];
 * otherwise the location is updated without the image.
 */
suspend fun DataScope.updateLocation(
    locationId: LocationId,
    callerId: CallerId?,
    edit: LocationEdit,
    isImageRequired: Boolean = true,
    isAdmin: Boolean = false,
): Outcome<Location> = transaction {
    val cityId = edit.city?.let { readOrCreateCity(it, edit.state) ?: error("city not found: $it") }
    val preparedEdit = prepareLocation(callerId, edit, isImageRequired).toDataOr { return@transaction it }

    log("updating location: ${preparedEdit.label}")
    val location = dao.location.update(locationId, cityId, callerId, preparedEdit, isAdmin)
        ?: return@transaction CoreProblem.Something
    callerId?.let { dao.editLog.create(EditType.Update, preparedEdit, locationId, it) }
    Ok(location)
}

/**
 * [edit] with its image stored, its address expanded and its time zone found from its point, or without the image
 * when it cannot be stored and not [isImageRequired].
 */
suspend fun DataScope.prepareLocation(
    callerId: CallerId?,
    edit: LocationEdit,
    isImageRequired: Boolean = true,
): Outcome<LocationEdit> {
    val image = when (val stored = checkImageAndStore(callerId, edit.locationId, edit.image, LocationTable)) {
        is Ok -> stored.data
        is Problem -> if (isImageRequired) return stored else null
    }
    val geoPoint = edit.geoPoint ?: error("GeoPoint not found")
    val timezoneId = TimeZones.zoneIdAt(geoPoint) ?: error("timezone query unsuccess")
    return Ok(edit.copy(image = image, address = edit.address?.expandAddress(), timezoneId = timezoneId))
}

//private suspend fun <T> DataScope.handleEdit(
//    edit: LocationEdit,
//    identity: StarIdentity,
//    block: suspend (CityId, SavedImageSet?) -> T?
//): T? {
//    val imageUserId = identity.starId.takeIf { edit.imageRef?.isRelative ?: false }
//    val imageSet = saveImages(imageUserId, edit.locationId, edit.imageRef, EventTable.imageConfig)
//    val cityId = readOrCreateCity(edit.city, edit.state)
//    return block(requireNotNull(cityId) { "city not found" }, imageSet)
//}

/** How far the crawler has gathered the events of a location, only one hosted by [hostId] when given, or `null` when none matches. */
suspend fun DataScope.readGatherStatus(locationId: LocationId, hostId: CallerId?): GatherEventStatus? {
    val check = dao.location.readFeedCheck(locationId, hostId) ?: return null
    val url = check.eventsUrl ?: return GatherEventStatus.Url
    check.checkedFeedAt ?: return GatherEventStatus.Unchecked
    val link = dao.link.readLink(url.normalize()) ?: return GatherEventStatus.Unchecked
    return when (val outcome = link.parseOutcome) {
        ParseOutcome.Complete, ParseOutcome.Partial ->
            GatherEventStatus.Ready(outcome, dao.event.readLatestEvents(locationId))
        else -> GatherEventStatus.Blocked(link.access, link.content, outcome)
    }
}

/**
 * Emails support of a new host claim by [identity] on [name], whose page is at [path]. A failed send is logged, and
 * the claim stands.
 */
internal suspend fun DataScope.sendHostClaimNotice(identity: Identity, name: String, path: String) {
    val email = dao.star.readAccount(identity.starId)?.email?.value ?: "none given"
    val pageUrl = "$hostAddress$path"
    val profileUrl = "$hostAddress${StarRoute(identity.username).toRelativePath()}"
    val claim = "${identity.username} claimed $name."
    val listed = "Every claim is listed on the front desk."

    val htmlBody = createHTML().html {
        body {
            p { +claim }
            p { +"Email: $email" }
            p { a(href = pageUrl) { +"Page" }; +" · "; a(href = profileUrl) { +"Profile" } }
            p { +listed }
        }
    }
    val textBody = "$claim\nEmail: $email\nPage: $pageUrl\nProfile: $profileUrl\n$listed"
    runCatching {
        val notice = Email(appEmail.support, appEmail.support, "Host claim: $name", htmlBody, textBody)
        client.postmark.sendEmail(notice).also { if (it.errorCode != 0) error("error code ${it.errorCode}") }
    }.onFailure { log("host claim notice not sent for $name: ${it.message}", Level.ERROR) }
}

/** Problems of hosting a location or an event. */
object HostProblem {
    val NotRegistered = Problem("Only a registered streetlighter can host. Sign up to claim it.")
}
