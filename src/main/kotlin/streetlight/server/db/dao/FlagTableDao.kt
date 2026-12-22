package streetlight.server.db.dao

import kampfire.api.Username
import klutch.db.DbService
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.data.*
import streetlight.server.db.tables.*
import kotlin.time.Instant
import kotlin.uuid.Uuid

class FlagTableDao: DbService() {

    /**
     * Keeps the report [newFlag] by [flaggerId] of [recordId], in place of their earlier report of the same record. A
     * message's text is copied onto the report when [flaggerId] is in its chat.
     */
    suspend fun upsertFlag(flaggerId: StarId, recordId: Uuid, newFlag: NewFlag, now: Instant) = dbQuery {
        val recordText = if (newFlag.recordType == RecordType.Message) readMessageText(flaggerId, recordId) else null
        val updated = FlagTable.update({ FlagTable.flaggerId.eq(flaggerId.value) and FlagTable.recordId.eq(recordId) }) {
            it[policyId] = newFlag.policyId?.value
            it[note] = newFlag.note
            it[this.recordText] = recordText
            it[resolvedAt] = null
            it[updatedAt] = now
        }
        if (updated == 0) {
            FlagTable.insert {
                it.createFlag(Flag(FlagId.random(), flaggerId, newFlag.policyId, recordId, newFlag.recordType, newFlag.note, recordText, null, now, now))
            }
        }
    }

    private fun readMessageText(starId: StarId, messageId: Uuid) = MessageTable
        .join(ChatStarTable, JoinType.INNER, MessageTable.chatId, ChatStarTable.chatId)
        .select(MessageTable.content)
        .where { MessageTable.id.eq(messageId) and ChatStarTable.starId.eq(starId.value) }
        .firstOrNull()?.get(MessageTable.content)

    /** The reports not yet resolved, newest first. */
    suspend fun readOpen(): List<FlagReport> = dbQuery {
        val rows = FlagTable
            .join(StarTable, JoinType.LEFT, FlagTable.flaggerId, StarTable.id)
            .join(PolicyTable, JoinType.LEFT, FlagTable.policyId, PolicyTable.id)
            .select(FlagTable.columns + StarTable.username + PolicyTable.label)
            .where { FlagTable.resolvedAt.isNull() }
            .orderBy(FlagTable.updatedAt, SortOrder.DESC)
            .toList()
        fun idsOf(type: RecordType) = rows.filter { it[FlagTable.recordType] == type }.map { it[FlagTable.recordId] }
        val paths = PostTable.join(GalaxyTable, JoinType.INNER, PostTable.galaxyId, GalaxyTable.id)
            .select(PostTable.id, GalaxyTable.slug)
            .where { PostTable.id.inList(idsOf(RecordType.Post)) }
            .associate { it[PostTable.id].value to "/g/${it[GalaxyTable.slug]}" } +
            GalaxyCommentTable.join(GalaxyTable, JoinType.INNER, GalaxyCommentTable.galaxyId, GalaxyTable.id)
                .select(GalaxyCommentTable.commentId, GalaxyTable.slug)
                .where { GalaxyCommentTable.commentId.inList(idsOf(RecordType.Comment)) }
                .associate { it[GalaxyCommentTable.commentId].value to "/g/${it[GalaxyTable.slug]}" } +
            MediaCommentTable.join(MediaTable, JoinType.INNER, MediaCommentTable.mediaId, MediaTable.id)
                .select(MediaCommentTable.commentId, MediaTable.slug)
                .where { MediaCommentTable.commentId.inList(idsOf(RecordType.Comment)) }
                .associate { it[MediaCommentTable.commentId].value to "/m/${it[MediaTable.slug]}" } +
            StarTable.select(StarTable.id, StarTable.username)
                .where { StarTable.id.inList(idsOf(RecordType.Star)) }
                .associate { it[StarTable.id].value to "/s/${it[StarTable.username]}" }
        rows.map {
            FlagReport(
                flag = it.toFlag(),
                reporter = it.getOrNull(StarTable.username)?.let(::Username),
                policyLabel = it.getOrNull(PolicyTable.label),
                recordPath = paths[it[FlagTable.recordId]],
            )
        }
    }

    /** Marks the report [flagId] resolved; false when there is no such report. */
    suspend fun resolve(flagId: FlagId, now: Instant) = dbQuery {
        FlagTable.update({ FlagTable.id.eq(flagId.value) }) {
            it[resolvedAt] = now
        } > 0
    }
}
