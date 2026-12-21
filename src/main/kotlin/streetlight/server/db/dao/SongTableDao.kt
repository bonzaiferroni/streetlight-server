package streetlight.server.db.dao

import klutch.db.DbService
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import streetlight.model.data.StarId
import streetlight.model.music.Song
import streetlight.model.music.SongId
import streetlight.server.db.tables.MusicTable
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

    /** The songs that [starId] wrote or has a music of. */
    suspend fun readStarSongIds(starId: StarId): Set<SongId> = dbQuery {
        val writtenIds = SongTable.select(SongTable.id).where { SongTable.starId.eq(starId.value) }
            .map { SongId(it[SongTable.id].value) }
        val playedIds = MusicTable.select(MusicTable.songId).where { MusicTable.starId.eq(starId.value) }
            .map { SongId(it[MusicTable.songId].value) }
        (writtenIds + playedIds).toSet()
    }

    /** Deletes those of [songIds] that no music is of. */
    suspend fun deleteUnusedSongs(songIds: Set<SongId>) = dbQuery {
        val usedIds = MusicTable.select(MusicTable.songId).where { MusicTable.songId.inList(songIds.map { it.value }) }
            .map { SongId(it[MusicTable.songId].value) }.toSet()
        SongTable.deleteWhere { SongTable.id.inList((songIds - usedIds).map { it.value }) }
    }
}
