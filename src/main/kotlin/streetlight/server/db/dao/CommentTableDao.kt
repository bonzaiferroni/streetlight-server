package streetlight.server.db.dao

import kampfire.api.Markdown
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import streetlight.model.data.StarId
import kampfire.api.toMarkdown
import kabinet.console.globalConsole
import kampfire.api.toUsername
import klutch.db.DbService
import klutch.db.model.CallerId
import klutch.db.readById
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.Join
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import streetlight.model.data.Comment
import streetlight.model.data.CommentId
import streetlight.model.data.GalaxyId
import streetlight.model.data.NewComment
import streetlight.model.data.PostId
import streetlight.model.data.SpaceType
import streetlight.model.data.UpdatedComment
import streetlight.server.db.tables.CommentRow
import streetlight.server.db.tables.CommentTable
import streetlight.server.db.tables.GalaxyCommentTable
import streetlight.server.db.tables.MediaCommentTable
import streetlight.server.db.tables.StarTable
import streetlight.server.db.tables.createComment
import streetlight.server.db.tables.updateComment
import streetlight.server.utils.toRecordId
import streetlight.server.utils.toRecordIdOrNull
import streetlight.server.utils.toStarId
import kotlin.time.Clock
import kotlin.uuid.Uuid

private val console = globalConsole.getHandle(CommentTableDao::class)

class CommentTableDao : DbService() {

    suspend fun create(comment: CommentRow) = dbQuery {
        CommentTable.insertAndGetId {
            it.createComment(comment)
        }
        CommentTable.readById(comment.commentId.value).toComment()
    }

    suspend fun readComment(commentId: CommentId) = dbQuery {
        CommentQuery.where { CommentTable.id.eq(commentId) }.firstOrNull()?.toComment()
    }

    suspend fun readComments(id: Uuid, space: SpaceType, limit: Int = 100) = when (space) {
        SpaceType.Galaxy -> readGalaxyTalk(GalaxyId(id), limit)
        SpaceType.Post -> readPostTalk(PostId(id), limit)
    }

    suspend fun writeComment(comment: NewComment, callerId: CallerId) = when (comment.spaceType) {
        SpaceType.Galaxy -> writeGalaxyComment(comment, callerId)
        SpaceType.Post -> writePostComment(comment, callerId)
    }

    suspend fun writeGalaxyComment(comment: NewComment, callerId: CallerId) = dbQuery {
        val commentId = insertComment(comment, callerId)
        GalaxyCommentTable.insert {
            it[GalaxyCommentTable.galaxyId] = comment.galaxyId.value
            it[GalaxyCommentTable.commentId] = commentId.value
        }
        commentId
    }

    suspend fun writePostComment(comment: NewComment, callerId: CallerId) = dbQuery {
        val commentId = insertComment(comment, callerId)
        MediaCommentTable.insert {
            it[MediaCommentTable.mediaId] = comment.postId.value
            it[MediaCommentTable.commentId] = commentId.value
        }
        commentId
    }

    private fun insertComment(comment: NewComment, callerId: CallerId): CommentId {
        val commentId = CommentId.random()
        CommentTable.insert {
            it.createComment(CommentRow(
                commentId = commentId,
                parentId = comment.parentId,
                starId = callerId.toStarId(),
                text = comment.text,
                updatedAt = Clock.System.now(),
                createdAt = Clock.System.now()
            ))
        }
        return commentId
    }

    suspend fun updateComment(comment: UpdatedComment, callerId: CallerId) = dbQuery {
        CommentTable.update({ CommentTable.id.eq(comment.commentId) and CommentTable.starId.eq(callerId.value) }) {
            it[CommentTable.text] = comment.text
        } == 1
    }

    suspend fun readGalaxyTalk(galaxyId: GalaxyId, limit: Int = 100) = dbQuery {
        GalaxyCommentQuery.where { GalaxyCommentTable.galaxyId.eq(galaxyId) }
            .orderBy(CommentTable.createdAt, SortOrder.DESC)
            .limit(limit)
            .map { it.toComment() }
    }

    suspend fun readPostTalk(postId: PostId, limit: Int = 100) = dbQuery {
        PostCommentQuery.where { MediaCommentTable.mediaId.eq(postId) }
            .orderBy(CommentTable.createdAt, SortOrder.DESC)
            .limit(limit)
            .map { it.toComment() }
    }

    suspend fun update(comment: CommentRow) = dbQuery {
        CommentTable.update({ CommentTable.id eq comment.commentId.value }) {
            it.updateComment(comment)
        }
        CommentTable.readById(comment.commentId.value).toComment()
    }

    /**
     * Deletes the comment [commentId] of [callerId], returning whether it is kept as deleted, to hold its replies, or
     * `null` when the caller wrote no such comment.
     */
    suspend fun deleteComment(commentId: CommentId, callerId: CallerId): Boolean? = dbQuery {
        val isAuthor = CommentTable.select(CommentTable.id)
            .where { CommentTable.id.eq(commentId) and CommentTable.starId.eq(callerId.value) }
            .any()
        if (!isAuthor) return@dbQuery null
        val hasReplies = CommentTable.select(CommentTable.id).where { CommentTable.parentId.eq(commentId.value) }.any()
        when (hasReplies) {
            true -> CommentTable.update({ CommentTable.id.eq(commentId) }) {
                it[CommentTable.text] = "".toMarkdown()
                it[CommentTable.starId] = null
            }
            false -> CommentTable.deleteWhere { id eq commentId.value }
        }
        hasReplies
    }

    /** Empties each comment of [starId] that leads to a reply by someone else, so it stays to hold the reply. */
    suspend fun emptyRepliedComments(starId: StarId) = dbQuery {
        val parentIds = CommentTable.select(CommentTable.id, CommentTable.parentId)
            .where { CommentTable.starId.eq(starId.value) }
            .associate { it[CommentTable.id].value to it[CommentTable.parentId]?.value }
        val keptIds = mutableSetOf<Uuid>()
        var repliedIds = CommentTable.select(CommentTable.parentId)
            .where {
                CommentTable.parentId.inList(parentIds.keys) and
                    (CommentTable.starId.neq(starId.value) or CommentTable.starId.isNull())
            }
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

    /** Clears [starId] from their comments, which then stay without them. */
    suspend fun clearStar(starId: StarId) = dbQuery {
        CommentTable.update({ CommentTable.starId.eq(starId.value) }) { it[CommentTable.starId] = null }
    }
}

private val GalaxyCommentQuery get() = GalaxyCommentTable
    .join(CommentTable, JoinType.LEFT, GalaxyCommentTable.commentId, CommentTable.id)
    .toCommentQuery()

private val PostCommentQuery get() = MediaCommentTable
    .join(CommentTable, JoinType.LEFT, MediaCommentTable.commentId, CommentTable.id)
    .toCommentQuery()

private val CommentQuery get() = CommentTable.join(StarTable, JoinType.LEFT, CommentTable.starId, StarTable.id)
    .select(CommentColumns)

private fun Join.toCommentQuery() = join(StarTable, JoinType.LEFT, CommentTable.starId, StarTable.id)
    .select(CommentColumns)

private fun ResultRow.toComment() = Comment(
    commentId = toRecordId(CommentTable.id),
    parentId = toRecordIdOrNull(CommentTable.parentId),
    username = getOrNull(StarTable.username)?.toUsername(),
    thumb = getOrNull(StarTable.image)?.thumb,
    text = this[CommentTable.text],
    lightCount = this[CommentTable.starCount],
    replyCount = this[CommentTable.replyCount],
    updatedAt = this[CommentTable.updatedAt],
    createdAt = this[CommentTable.createdAt],
)

private val CommentColumns = listOf(
    CommentTable.id,
    CommentTable.parentId,
    CommentTable.text,
    CommentTable.updatedAt,
    CommentTable.createdAt,
    CommentTable.replyCount,
    CommentTable.starCount,
    StarTable.username,
    StarTable.image,
)