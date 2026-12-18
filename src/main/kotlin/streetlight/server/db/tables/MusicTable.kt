package streetlight.server.db.tables

import klutch.db.SyncValueTrigger
import klutch.db.jsonbConfig
import klutch.db.model.CallerId
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb
import streetlight.model.music.Chroma
import streetlight.model.music.Key
import streetlight.model.music.Mode
import streetlight.model.music.Music
import streetlight.model.music.Section
import streetlight.model.music.SectionId
import streetlight.model.music.ShareStatus
import streetlight.model.music.TrackId
import streetlight.model.music.toMeterOrNull
import streetlight.server.utils.toRecordId
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The musics published by stars, each under the id it has on the device it came from. */
object MusicTable : UuidTable("music") {
    val songId = reference("song_id", SongTable, ReferenceOption.RESTRICT).index()
    val starId = reference("star_id", StarTable, ReferenceOption.CASCADE).index()
    val originId = reference("origin_id", MusicTable, ReferenceOption.SET_NULL).index().nullable()
    val username = text("username").nullable()
    val shareStatus = enumeration<ShareStatus>("share_status")
    val name = text("name")
    val tonic = integer("tonic")
    val mode = enumerationByName<Mode>("mode", 20)
    val meter = text("meter").transform({ it.toMeterOrNull() ?: error("unknown meter $it") }, { it.toString() })
    val bpm = integer("bpm")
    val capo = integer("capo").nullable()
    val sections = jsonb<List<Section>>("sections", jsonbConfig)
    val arrangement = array<Uuid>("arrangement")
    val trackOrder = array<Uuid>("track_order")
    val updatedAt = timestamp("updated_at")
    val createdAt = timestamp("created_at")
}

val musicUsernameSync = SyncValueTrigger(MusicTable.starId, MusicTable.username, StarTable, StarTable.username)

fun ResultRow.toMusic() = Music(
    musicId = toRecordId(MusicTable.id),
    songId = toRecordId(MusicTable.songId),
    name = this[MusicTable.name],
    key = Key(Chroma.of(this[MusicTable.tonic]), this[MusicTable.mode]),
    meter = this[MusicTable.meter],
    bpm = this[MusicTable.bpm],
    capo = this[MusicTable.capo],
    sections = this[MusicTable.sections],
    arrangement = this[MusicTable.arrangement].map { SectionId(it) },
    trackOrder = this[MusicTable.trackOrder].map { TrackId(it) },
)

/** Writes a new [music] of [callerId], as [updateMusic] does. */
fun UpdateBuilder<*>.createMusic(music: Music, shareStatus: ShareStatus, callerId: CallerId) {
    this[MusicTable.id] = music.musicId.value
    this[MusicTable.songId] = music.songId.value
    this[MusicTable.starId] = callerId.value
    this[MusicTable.createdAt] = Clock.System.now()
    updateMusic(music, shareStatus)
}

/** Writes [music], without its sections and their order when [shareStatus] is private. Its song stays as it was. */
fun UpdateBuilder<*>.updateMusic(music: Music, shareStatus: ShareStatus) {
    val isPublic = shareStatus == ShareStatus.Public
    this[MusicTable.shareStatus] = shareStatus
    this[MusicTable.name] = music.name
    this[MusicTable.tonic] = music.key.tonic.value
    this[MusicTable.mode] = music.key.mode
    this[MusicTable.meter] = music.meter
    this[MusicTable.bpm] = music.bpm
    this[MusicTable.capo] = music.capo
    this[MusicTable.sections] = if (isPublic) music.sections else emptyList()
    this[MusicTable.arrangement] = if (isPublic) music.arrangement.map { it.value } else emptyList()
    this[MusicTable.trackOrder] = if (isPublic) music.trackOrder.map { it.value } else emptyList()
    this[MusicTable.updatedAt] = Clock.System.now()
}
