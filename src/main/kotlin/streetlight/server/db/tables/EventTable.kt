package streetlight.server.db.tables

import streetlight.model.data.ImageTarget
import klutch.db.CounterTrigger
import klutch.db.SyncValueTrigger
import klutch.db.image
import klutch.db.jsonbConfig
import klutch.db.model.CallerId
import klutch.db.tables.SlugRecord
import klutch.db.tables.SlugTable
import klutch.utils.transformMarkdown
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb
import streetlight.model.data.Event
import streetlight.model.data.EventStatus
import koala.model.ExtraLink

object EventTable : UuidTable("event"), SlugTable, ImageColumnTable {
    val hostId = reference("host_id", StarTable, onDelete = ReferenceOption.SET_NULL).nullable().index()
    val scoutId = reference("scout_id", StarTable, onDelete = ReferenceOption.SET_NULL).nullable().index()
    val locationId = reference("location_id", LocationTable, onDelete = ReferenceOption.CASCADE)
    val currentRequestId = reference("current_song_id", RequestTable, onDelete = ReferenceOption.SET_NULL).nullable()
    override val slug = text("slug").uniqueIndex()
    override val pastSlug = text("past_slug").index().nullable()
    val host = text("host").index().nullable()
    val hostedAt = timestamp("hosted_at").nullable()
    val scout = text("scout").index().nullable()
    val locationSlug = text("location_slug").index().default("")
    val title = text("title")
    val description = text("description").transformMarkdown().nullable()
    val tags = array<String>("tags").nullable()
    val status = enumeration<EventStatus>("status")
    val contact = text("contact").nullable()
    val ageMin = integer("age_min").nullable()
    val cost = float("cost").nullable()
    val visibility = integer("visibility").nullable()
    val links = jsonb<List<ExtraLink>>("links", jsonbConfig).nullable()
    val website = text("url").nullable()
    override val image = image("image").nullable()
    override val imageTarget = ImageTarget.Event
    val streamUrl = text("stream_url").nullable()
    val timeZoneId = text("time_zone_id")
    val starCount = integer("star_count").default(0)
    val startsAt = timestamp("starts_at").nullable().index()
    val endsAt = timestamp("ends_at").nullable()
    val updatedAt = timestamp("updated_at")
    val createdAt = timestamp("created_at")

    init {
        index(null, false, tags, indexType = "GIN")
    }
}
// td:
// val doorsAt = timestamp("doors_at").nullable()

val eventStarCountTrigger = CounterTrigger(EventTable, EventStarTable, EventStarTable.eventId, EventTable.starCount)
val eventLocationSlugSync = SyncValueTrigger(EventTable.locationId, EventTable.locationSlug, LocationTable, LocationTable.slug)
val eventHostSync = SyncValueTrigger(EventTable.hostId, EventTable.host, StarTable, StarTable.username)
val eventScoutSync = SyncValueTrigger(EventTable.scoutId, EventTable.scout, StarTable, StarTable.username)

/** Joins each event's location. */
fun EventTable.joinWith(table: LocationTable) = join(table, JoinType.INNER, locationId, table.id)

fun UpdateBuilder<*>.createEvent(event: Event, scoutId: CallerId?, hostId: CallerId?, slugRecord: SlugRecord) {
    this[EventTable.id] = event.eventId.value
    this[EventTable.scoutId] = scoutId?.value
    this[EventTable.hostId] = hostId?.value
    this[EventTable.hostedAt] = hostId?.let { event.createdAt }
    this[EventTable.locationId] = event.locationId.value
    this[EventTable.currentRequestId] = event.currentRequestId?.value
    this[EventTable.createdAt] = event.createdAt
    updateEvent(event, slugRecord)
}

fun UpdateBuilder<*>.updateEvent(event: Event, slugRecord: SlugRecord) {
    this[EventTable.slug] = slugRecord.slug.value
    this[EventTable.pastSlug] = slugRecord.pastSlug?.value
    this[EventTable.website] = event.url?.value
    this[EventTable.streamUrl] = event.streamUrl
    this[EventTable.title] = event.title
    this[EventTable.description] = event.description
    this[EventTable.tags] = event.tags?.map { it.name }
    this[EventTable.status] = event.status
    this[EventTable.contact] = event.contact
    this[EventTable.ageMin] = event.ageMin
    this[EventTable.cost] = event.cost
    this[EventTable.visibility] = event.visibility
    this[EventTable.links] = event.links
    this[EventTable.image] = event.image
    this[EventTable.timeZoneId] = event.timeZone.id
    this[EventTable.startsAt] = event.startsAt
    this[EventTable.endsAt] = event.endsAt
    this[EventTable.updatedAt] = event.updatedAt
}