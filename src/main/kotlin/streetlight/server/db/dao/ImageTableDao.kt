package streetlight.server.db.dao

import kampfire.model.Url
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.castTo
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.or
import streetlight.server.db.tables.StarTable
import streetlight.server.db.tables.SkillTable
import streetlight.server.db.tables.OfferingTable
import streetlight.server.db.tables.MediaTable
import streetlight.server.db.tables.EventTable
import streetlight.server.db.tables.LocationTable
import streetlight.server.db.tables.GalaxyTable
import streetlight.server.db.tables.CityTable
import kampfire.api.TableId
import klutch.db.DbService
import klutch.db.read
import klutch.db.whereWith
import klutch.utils.eq
import koala.ImageId
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import streetlight.model.data.StarId
import streetlight.model.data.ImageRecord
import streetlight.server.db.tables.ImageColumnTable
import streetlight.server.db.tables.ImageTable
import streetlight.server.db.tables.toImageRecord
import streetlight.server.db.tables.createImage
import streetlight.server.db.tables.toImage
import kotlin.uuid.Uuid

class ImageTableDao : DbService() {

    suspend fun create(userFile: ImageRecord): ImageId = dbQuery {
        ImageTable.insertAndGetId {
            it.createImage(userFile)
        }.value.let { ImageId(it) }
    }

    suspend fun delete(imageId: ImageId) = dbQuery {
        ImageTable.deleteWhere { ImageTable.id.eq(imageId.value) }
    }

    suspend fun readRecord(imageId: ImageId) = dbQuery {
        ImageTable.read { it.id.eq(imageId) }.firstOrNull()?.toImageRecord()
    }

    /** The image on the row [id] of [table], or `null` when it has none. */
    suspend fun <T> readTableImage(table: T, id: TableId<Uuid>) where T: UuidTable, T: ImageColumnTable = dbQuery {
        table.select(table.image).where { table.id.eq(id) }.firstOrNull()?.getOrNull(table.image)
    }

    suspend fun readImage(imageId: ImageId) = dbQuery {
        ImageTable.select(ImageQuery.columns).whereWith(ImageTable) { id.eq(imageId) }.singleOrNull()?.toImage()
    }

    suspend fun readUserFiles(userId: StarId) = dbQuery {
        ImageTable.read { ImageTable.starId.eq(userId.value) }.map { it.toImageRecord() }
    }

    suspend fun readUserFiles(userId: StarId, count: Int) = dbQuery {
        ImageTable.read { ImageTable.starId.eq(userId.value) }
            .orderBy(ImageTable.createdAt, SortOrder.DESC_NULLS_LAST)
            .limit(count)
            .map { it.toImageRecord() }
    }

    /** The images [starId] uploaded, and those on their own records, which may have been downloaded for them. */
    suspend fun readStarImages(starId: StarId): List<ImageRecord> = dbQuery {
        val urls = StarTable.readImageUrls(StarTable.id.eq(starId.value)) +
            MediaTable.readImageUrls(MediaTable.starId.eq(starId.value)) +
            SkillTable.readImageUrls(SkillTable.starId.eq(starId.value)) +
            OfferingTable.readImageUrls(OfferingTable.starId.eq(starId.value))
        ImageTable.read { it.starId.eq(starId.value) or it.url.inList(urls) }.map { it.toImageRecord() }
    }

    /** Whether any record shows the image [imageId]. */
    suspend fun isImageUsed(imageId: ImageId): Boolean = dbQuery {
        imageColumns.any { it.holdsFile(imageId.value) }
    }
}

/** Every column that may show a stored image. */
private val imageColumns: List<Column<*>> = listOf(
    StarTable.image, SkillTable.image, OfferingTable.image, MediaTable.image, EventTable.image, LocationTable.image,
    GalaxyTable.image, CityTable.image, StarTable.design, MediaTable.design, LocationTable.design, GalaxyTable.design,
)

/** Whether a row of this json column names the stored file [id], whose filename begins with its id. */
internal fun Column<*>.holdsFile(id: Uuid) = table.select(this)
    .where { castTo<String>(TextColumnType()).like("%$id%") }
    .limit(1).any()

private fun <T> T.readImageUrls(condition: Op<Boolean>): List<Url> where T: UuidTable, T: ImageColumnTable =
    select(image).where { condition }.mapNotNull { it[image]?.url }

object ImageQuery {
    val columns = with(ImageTable) {
        listOf(id, url, name, aspect, description, attribution, attributionUrl, caption, variants)
    }
}
