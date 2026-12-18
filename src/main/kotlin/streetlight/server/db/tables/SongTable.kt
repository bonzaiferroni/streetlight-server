package streetlight.server.db.tables

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.datetime.timestamp
import klutch.db.model.CallerId
import streetlight.model.music.Song
import streetlight.server.utils.toRecordId
import java.text.Normalizer
import kotlin.time.Clock

/**
 * The songs that musics are of, each the one row for its title and artist, whoever shares a music of it. A song names
 * the star whose original it is, or none.
 */
object SongTable : UuidTable("song") {
    val starId = reference("star_id", StarTable, onDelete = ReferenceOption.SET_NULL).nullable()
    val title = text("title")
    val artist = text("artist")
    val matchKey = text("match_key").uniqueIndex()
    val createdAt = timestamp("created_at")
}

fun ResultRow.toSong() = Song(
    songId = toRecordId(SongTable.id),
    title = this[SongTable.title],
    artist = this[SongTable.artist],
)

fun UpdateBuilder<*>.createSong(song: Song, starId: CallerId?) {
    this[SongTable.id] = song.songId.value
    this[SongTable.starId] = starId?.value
    this[SongTable.title] = song.title
    this[SongTable.artist] = song.artist
    this[SongTable.matchKey] = songMatchKeyOf(song.title, song.artist)
    this[SongTable.createdAt] = Clock.System.now()
}

/** The key that spellings of one song share: [title] and [artist] without case, punctuation or extra spaces. */
fun songMatchKeyOf(title: String, artist: String) = listOf(title, artist).joinToString("|") { text ->
    val normal = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase().trim()
    val words = normal.filter { it.isLetterOrDigit() || it.isWhitespace() }.split(WHITESPACE).filter { it.isNotEmpty() }
    // a title of punctuation alone is matched as written
    words.joinToString(" ").ifEmpty { normal }
}

private val WHITESPACE = Regex("\\s+")
