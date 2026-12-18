package streetlight.server.db.dao

import klutch.db.DbService
import klutch.db.model.CallerId
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.data.StarId
import streetlight.model.music.MusicId
import streetlight.model.music.MusicShareContent
import streetlight.model.music.ShareStatus
import streetlight.model.music.orderTracks
import streetlight.server.db.tables.MusicTable
import streetlight.server.db.tables.SongTable
import streetlight.server.db.tables.TrackTable
import streetlight.server.db.tables.createMusic
import streetlight.server.db.tables.createTrack
import streetlight.server.db.tables.toMusic
import streetlight.server.db.tables.toSong
import streetlight.server.db.tables.toTrack
import streetlight.server.db.tables.updateMusic
import streetlight.server.utils.toRecordId

class MusicTableDao(private val songDao: SongTableDao): DbService() {
    /** The music [musicId] as it is shared, or `null` when the server holds none. */
    suspend fun readShare(musicId: MusicId) = dbQuery {
        MusicTable.innerJoin(SongTable).selectAll().where { MusicTable.id.eq(musicId) }.singleOrNull()?.let { row ->
            val music = row.toMusic()
            MusicShareContent(
                song = row.toSong(),
                music = music,
                tracks = TrackTable.selectAll().where { TrackTable.musicId.eq(musicId) }
                    .map { it.toTrack() }.orderTracks(music.trackOrder),
                shareStatus = row[MusicTable.shareStatus],
                starId = row.toRecordId<StarId>(MusicTable.starId),
            )
        }
    }

    /**
     * Holds [content] as [callerId]'s, in place of what was held of its music, and returns it as held, or `null` when
     * the music is another star's. The first share settles its song, which later ones leave as it is.
     */
    suspend fun share(content: MusicShareContent, callerId: CallerId): MusicShareContent? = dbQuery {
        val music = content.music
        val musicId = music.musicId
        require(content.tracks.all { it.musicId == musicId }) { "track of another music" }

        val held = MusicTable.selectAll().where { MusicTable.id.eq(musicId) }.singleOrNull()
        if (held == null) {
            val song = songDao.findOrCreate(content.song)
            MusicTable.insert {
                it.createMusic(music.copy(songId = song.songId), content.shareStatus, callerId)
            }
        } else {
            if (held[MusicTable.starId].value != callerId.value) return@dbQuery null
            MusicTable.update({ MusicTable.id.eq(musicId) }) { it.updateMusic(music, content.shareStatus) }
            TrackTable.deleteWhere { TrackTable.musicId.eq(musicId) }
        }
        if (content.shareStatus == ShareStatus.Public) {
            TrackTable.batchInsert(content.tracks) { createTrack(it) }
        }
        readShare(musicId)
    }
}
