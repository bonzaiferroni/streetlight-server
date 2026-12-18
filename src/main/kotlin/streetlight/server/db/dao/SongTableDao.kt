package streetlight.server.db.dao

import klutch.db.DbService
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import streetlight.model.music.Song
import streetlight.model.music.SongId
import streetlight.server.db.tables.SongTable
import streetlight.server.db.tables.createSong
import streetlight.server.db.tables.songMatchKeyOf
import streetlight.server.db.tables.toSong

class SongTableDao: DbService() {
    suspend fun readSong(songId: SongId) = dbQuery {
        SongTable.selectAll().where { SongTable.id.eq(songId) }.singleOrNull()?.toSong()
    }

    /** The song held under the id of [song], else the one with its title and artist, else [song] itself, now held. */
    suspend fun findOrCreate(song: Song): Song = dbQuery {
        readSong(song.songId) ?: run {
            // ignored when the title and artist are already held
            SongTable.insertIgnore { it.createSong(song, null) }
            SongTable.selectAll().where { SongTable.matchKey.eq(songMatchKeyOf(song.title, song.artist)) }
                .single().toSong()
        }
    }
}
