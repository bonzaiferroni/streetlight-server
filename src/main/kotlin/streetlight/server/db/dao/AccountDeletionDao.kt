package streetlight.server.db.dao

import kampfire.api.Markdown
import kampfire.model.Url
import klutch.db.DbService
import klutch.db.read
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.castTo
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.data.Audio
import streetlight.model.data.ImageRecord
import streetlight.model.data.StarId
import streetlight.server.db.tables.AudioTable
import streetlight.server.db.tables.CityTable
import streetlight.server.db.tables.CommentTable
import streetlight.server.db.tables.EventTable
import streetlight.server.db.tables.GalaxyTable
import streetlight.server.db.tables.ImageColumnTable
import streetlight.server.db.tables.ImageTable
import streetlight.server.db.tables.LocationTable
import streetlight.server.db.tables.MediaTable
import streetlight.server.db.tables.MusicTable
import streetlight.server.db.tables.OfferingTable
import streetlight.server.db.tables.PostTable
import streetlight.server.db.tables.SkillTable
import streetlight.server.db.tables.SongTable
import streetlight.server.db.tables.StarTable
import streetlight.server.db.tables.toAudio
import streetlight.server.db.tables.toImageRecord
import kotlin.uuid.Uuid

/** Deletes a star across the tables that hold what they shared. */
class AccountDeletionDao: DbService() {

    /**
     * Deletes [starId] with everything of theirs that is not public, and returns the files nothing uses any longer.
     * Their posts are swept as well, unless they chose to leave them.
     */
    suspend fun deleteStar(starId: StarId): UnusedFiles = dbQuery {
        val sweepsPosts = StarTable.select(StarTable.sweepPostsOnDelete).where { StarTable.id.eq(starId.value) }
            .singleOrNull()?.let { it[StarTable.sweepPostsOnDelete] }
            ?: return@dbQuery UnusedFiles(emptyList(), emptyList())
        val images = readStarImages(starId)
        val audios = AudioTable.read { it.starId.eq(starId.value) }.map { it.toAudio() }
        val songIds = readStarSongIds(starId)

        when (sweepsPosts) {
            true -> emptyRepliedComments(starId)
            false -> releasePosts(starId)
        }
        StarTable.deleteWhere { StarTable.id.eq(starId.value) }
        deleteUnusedSongs(songIds)

        UnusedFiles(
            images = images.filter { image -> imageColumns.none { it.holds(image.imageId.value) } },
            audios = audios.filter { audio -> !MediaTable.meta.holds(audio.audioId.value) },
        )
    }
}

/** The stored files that no record uses. */
data class UnusedFiles(
    val images: List<ImageRecord>,
    val audios: List<Audio>,
)

/** Every column that may show a stored image. */
private val imageColumns: List<Column<*>> = listOf(
    StarTable.image, SkillTable.image, OfferingTable.image, MediaTable.image, EventTable.image, LocationTable.image,
    GalaxyTable.image, CityTable.image, StarTable.design, MediaTable.design, LocationTable.design, GalaxyTable.design,
)

/** Whether a row holds the file [id] in this json column. The name of a file begins with its id. */
private fun Column<*>.holds(id: Uuid) = table.select(this)
    .where { castTo<String>(TextColumnType()).like("%$id%") }
    .limit(1).any()

/** The images [starId] uploaded, and those on their own records, which may have been downloaded for them. */
private fun readStarImages(starId: StarId): List<ImageRecord> {
    val urls = StarTable.readImageUrls(StarTable.id.eq(starId.value)) +
        MediaTable.readImageUrls(MediaTable.starId.eq(starId.value)) +
        SkillTable.readImageUrls(SkillTable.starId.eq(starId.value)) +
        OfferingTable.readImageUrls(OfferingTable.starId.eq(starId.value))
    return ImageTable.read { it.starId.eq(starId.value) or it.url.inList(urls) }.map { it.toImageRecord() }
}

private fun <T> T.readImageUrls(condition: Op<Boolean>): List<Url> where T: UuidTable, T: ImageColumnTable =
    select(image).where { condition }.mapNotNull { it[image]?.url }

/** The songs that [starId] wrote or has a music of. */
private fun readStarSongIds(starId: StarId): Set<Uuid> {
    val writtenIds = SongTable.select(SongTable.id).where { SongTable.starId.eq(starId.value) }.map { it[SongTable.id].value }
    val playedIds = MusicTable.select(MusicTable.songId).where { MusicTable.starId.eq(starId.value) }.map { it[MusicTable.songId].value }
    return (writtenIds + playedIds).toSet()
}

private fun deleteUnusedSongs(songIds: Set<Uuid>) {
    val usedIds = MusicTable.select(MusicTable.songId).where { MusicTable.songId.inList(songIds) }
        .map { it[MusicTable.songId].value }.toSet()
    SongTable.deleteWhere { SongTable.id.inList(songIds - usedIds) }
}

/** Empties each comment of [starId] that leads to a reply by someone else, so it stays to hold the reply. */
private fun emptyRepliedComments(starId: StarId) {
    val parentIds = CommentTable.select(CommentTable.id, CommentTable.parentId)
        .where { CommentTable.starId.eq(starId.value) }
        .associate { it[CommentTable.id].value to it[CommentTable.parentId]?.value }
    val keptIds = mutableSetOf<Uuid>()
    var repliedIds = CommentTable.select(CommentTable.parentId)
        .where { CommentTable.parentId.inList(parentIds.keys) and (CommentTable.starId.neq(starId.value) or CommentTable.starId.isNull()) }
        .mapNotNull { it[CommentTable.parentId]?.value }

    // walk up through the star's own comments
    while (repliedIds.isNotEmpty()) {
        repliedIds = repliedIds.filter { keptIds.add(it) }.mapNotNull { parentIds[it] }.filter { it in parentIds }
    }

    CommentTable.update({ CommentTable.id.inList(keptIds) }) {
        it[CommentTable.text] = Markdown.Empty
        it[CommentTable.starId] = null
    }
}

/** Clears [starId] from their posts, comments and media, which then stay without them. */
private fun releasePosts(starId: StarId) {
    PostTable.update({ PostTable.starId.eq(starId.value) }) { it[PostTable.starId] = null }
    CommentTable.update({ CommentTable.starId.eq(starId.value) }) { it[CommentTable.starId] = null }
    MediaTable.update({ MediaTable.starId.eq(starId.value) }) { it[MediaTable.starId] = null }
}
