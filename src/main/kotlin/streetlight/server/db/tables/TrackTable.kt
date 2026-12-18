package streetlight.server.db.tables

import klutch.db.jsonbConfig
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.json.jsonb
import streetlight.model.music.Track
import streetlight.model.music.TrackType

/** The tracks of each published music, each held whole under the id it has on the device it came from. */
object TrackTable : UuidTable("track") {
    val musicId = reference("music_id", MusicTable, ReferenceOption.CASCADE).index()
    val trackType = enumerationByName<TrackType>("track_type", 20)
    val track = jsonb<Track>("track", jsonbConfig)
}

fun ResultRow.toTrack() = this[TrackTable.track]

fun UpdateBuilder<*>.createTrack(track: Track) {
    this[TrackTable.id] = track.trackId.value
    this[TrackTable.musicId] = track.musicId.value
    this[TrackTable.trackType] = track.trackType
    this[TrackTable.track] = track
}
