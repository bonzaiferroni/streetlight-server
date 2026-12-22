package streetlight.server.db.dao

import klutch.db.DbService
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import streetlight.model.data.StarId
import streetlight.server.db.tables.BlockTable
import kotlin.time.Instant

class BlockTableDao: DbService() {

    /** Blocks [blockedId] from reaching [blockerId]; blocking again changes nothing. */
    suspend fun block(blockerId: StarId, blockedId: StarId, now: Instant) = dbQuery {
        BlockTable.insertIgnore {
            it[BlockTable.blockerId] = blockerId.value
            it[BlockTable.blockedId] = blockedId.value
            it[createdAt] = now
        }
    }

    suspend fun unblock(blockerId: StarId, blockedId: StarId) = dbQuery {
        BlockTable.deleteWhere { BlockTable.blockerId.eq(blockerId.value) and BlockTable.blockedId.eq(blockedId.value) }
    }

    /** Whether any of [recipientIds] has blocked [senderId]. */
    suspend fun isBlocked(senderId: StarId, recipientIds: List<StarId>) = dbQuery {
        BlockTable.select(BlockTable.blockerId)
            .where { BlockTable.blockedId.eq(senderId.value) and BlockTable.blockerId.inList(recipientIds.map { it.value }) }
            .limit(1).any()
    }
}
