package streetlight.server.db.tables

import streetlight.model.data.ImageTarget
import klutch.db.CounterTrigger
import klutch.db.SyncValueTrigger
import klutch.db.image
import klutch.db.jsonbConfig
import klutch.db.model.CallerId
import klutch.utils.*
import klutch.db.point
import klutch.db.tables.SlugRecord
import klutch.db.tables.SlugTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.datetime.timestamp
import kotlin.time.Clock
import org.jetbrains.exposed.v1.json.jsonb
import koala.model.ExtraLink
import streetlight.model.data.HoursSchedule
import streetlight.model.data.Location
import streetlight.model.data.PageDesign
import streetlight.model.data.ParseMode

object LocationTable: UuidTable("location"), SlugTable, ImageColumnTable {
    val hostId = reference("host_id", StarTable, ReferenceOption.SET_NULL).nullable()
    val scoutId = reference("scout_id", StarTable, ReferenceOption.SET_NULL).nullable()
    val cityId = reference("city_id", CityTable).nullable()
    val mapId = long("map_Id").nullable().uniqueIndex()
    val timezoneId = text("timezone_id").default("America/Denver") // td: remove default
    override val slug = text("slug").uniqueIndex()
    override val pastSlug = text("past_slug").index().nullable()
    val host = text("host").index().nullable()
    val hostedAt = timestamp("hosted_at").nullable()
    val scout = text("scout").index().nullable()
    val name = text("name").nullable()
    val description = text("description").transformMarkdown().nullable()
    val address = text("address").nullable()
    val city = text("city").nullable()
    val state = text("state").nullable()
    val geoPoint = point("geo_point")
    val mapRank = float("map_rank").nullable()
    val mapCategory = text("map_category").nullable()
    val mapType = text("map_type").nullable()
    val mapPriority = double("map_priority").nullable()
    val resources = array<Int>("resources")
    val tags = array<String>("tags").nullable()
    val hours = jsonb<HoursSchedule>("hours", jsonbConfig).nullable()
    val parseMode = enumeration<ParseMode>("parse_mode").nullable()
    val design = jsonb<PageDesign>("design", jsonbConfig).nullable()
    val website = text("link").nullable()
    val starCount = integer("star_count").default(0)
    val eventCount = integer("event_count").default(0)
    val links = jsonb<List<ExtraLink>>("links", jsonbConfig).nullable()
    val eventsUrl = text("events_url").nullable()
    override val image = image("image").nullable()
    override val imageTarget = ImageTarget.Location
    val checkedFeedAt = timestamp("checked_feed_at").nullable()
    val checkedAt = timestamp("checked_at").nullable()
    val updatedAt = timestamp("updated_at")
    val createdAt = timestamp("created_at")

    init {
        index(null, false, tags, indexType = "GIN")
    }
}

val locationCitySync = SyncValueTrigger(LocationTable.cityId, LocationTable.city, CityTable, CityTable.name)
val locationStateSync = SyncValueTrigger(LocationTable.cityId, LocationTable.state, CityTable, CityTable.state)
val locationHostSync = SyncValueTrigger(LocationTable.hostId, LocationTable.host, StarTable, StarTable.username)
val locationScoutSync = SyncValueTrigger(LocationTable.scoutId, LocationTable.scout, StarTable, StarTable.username)
val locationStarCountTrigger = CounterTrigger(LocationTable, LocationStarTable, LocationStarTable.locationId, LocationTable.starCount)

/** Left joins each location's events, limited by [additionalConstraint]. */
fun LocationTable.joinWith(table: EventTable, additionalConstraint: (() -> Op<Boolean>)? = null) =
    join(table, JoinType.LEFT, id, table.locationId, additionalConstraint = additionalConstraint)

// Updaters
fun UpdateBuilder<*>.createLocation(location: Location, starId: CallerId?, hostId: CallerId?, slugRecord: SlugRecord) {
    this[LocationTable.id] = location.locationId.value
    this[LocationTable.scoutId] = starId?.value
    this[LocationTable.createdAt] = location.createdAt
    updateLocation(location, hostId, slugRecord)
}

/** Writes [location], and [hostId] as its new host when given; a `null` host leaves the current one. */
fun UpdateBuilder<*>.updateLocation(location: Location, hostId: CallerId?, slugRecord: SlugRecord) {
    hostId?.let {
        this[LocationTable.hostId] = it.value
        this[LocationTable.hostedAt] = Clock.System.now()
    }
    this[LocationTable.slug] = slugRecord.slug.value
    this[LocationTable.pastSlug] = slugRecord.pastSlug?.value
    this[LocationTable.mapId] = location.mapId
    this[LocationTable.timezoneId] = location.timezoneId
    this[LocationTable.cityId] = location.cityId?.value
    // this[LocationTable.ownerId] = ownerId?.toUUID() // td: set owner identity with special pipeline
    this[LocationTable.name] = location.name
    this[LocationTable.description] = location.description
    this[LocationTable.address] = location.address
    this[LocationTable.geoPoint] = location.geoPoint.toPGpoint()
    this[LocationTable.mapCategory] = location.mapCategory
    this[LocationTable.mapType] = location.mapType
    this[LocationTable.mapRank] = location.mapRank
    this[LocationTable.resources] = location.resources.map { it.ordinal }
    this[LocationTable.tags] = location.tags?.map { it.name }
    this[LocationTable.hours] = location.hours
    this[LocationTable.website] = location.url?.value
    this[LocationTable.eventsUrl] = location.eventsUrl?.value
    this[LocationTable.links] = location.extraLinks
    this[LocationTable.updatedAt] = location.updatedAt
    this[LocationTable.image] = location.image
}