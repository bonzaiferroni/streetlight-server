package streetlight.server.db.tables

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

/** Each streetlighter's blocks: whose messages no longer reach them. */
object BlockTable: Table("block") {
    val blockerId = reference("blocker_id", StarTable, ReferenceOption.CASCADE)
    val blockedId = reference("blocked_id", StarTable, ReferenceOption.CASCADE).index()
    val createdAt = timestamp("created_at")

    override val primaryKey = PrimaryKey(blockerId, blockedId)
}
