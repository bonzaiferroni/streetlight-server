package streetlight.server.api

import kampfire.api.Username
import kampfire.api.toMarkdown
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import streetlight.model.Api
import streetlight.model.data.CommentId
import streetlight.model.data.DeletedComment
import streetlight.model.data.NewComment
import streetlight.model.data.SpaceType
import streetlight.model.data.UpdatedComment
import streetlight.server.db.tables.CommentTable
import streetlight.server.seedGalaxy
import streetlight.server.toDataOrThrow
import streetlight.server.toProblemOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TalkApiTest : ApiTest() {

    @Test
    fun `a signed-in user's comment is stored under their username`() = runApiTest {
        val starId = registerUser("alice")
        val galaxyId = server.seedGalaxy(starId)
        signInAs("alice")

        postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, null, TEXT.toMarkdown())).toDataOrThrow()

        val comments = getApi(Api.Talk.ReadGalaxy, galaxyId).toDataOrThrow()
        assertEquals(1, comments.size, "the galaxy should hold the comment")
        assertEquals(Username("alice"), comments.single().username, "the comment should name its author")
        assertEquals(TEXT, comments.single().text.value)
    }

    @Test
    fun `a signed-out user cannot comment`() = runApiTest {
        val starId = registerUser("alice")
        val galaxyId = server.seedGalaxy(starId)

        postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, null, TEXT.toMarkdown())).toProblemOrThrow()

        assertEquals(0, commentCount(), "a signed-out user should leave no comment behind")
    }

    @Test
    fun `a comment appears in the history of its space`() = runApiTest {
        val starId = registerUser("alice")
        val galaxyId = server.seedGalaxy(starId)
        signInAs("alice")
        postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, null, TEXT.toMarkdown())).toDataOrThrow()

        val history = getApi(Api.Talk.ReadHistory) {
            writeParam(it.spaceId, galaxyId.value)
            writeParam(it.spaceType, SpaceType.Galaxy)
        }.toDataOrThrow()

        assertEquals(listOf(TEXT), history.map { it.text.value }, "the history should hold the comment")
    }

    @Test
    fun `only the author of a comment can update it`() = runApiTest {
        val starId = registerUser("alice")
        val galaxyId = server.seedGalaxy(starId)
        signInAs("alice")
        val commentId = postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, null, TEXT.toMarkdown())).toDataOrThrow()

        registerUser("bob")
        signInAs("bob")
        val updatedByOther = postApi(Api.Talk.UpdateComment, UpdatedComment(commentId, galaxyId.value, "Bob's edit".toMarkdown())).toDataOrThrow()
        assertEquals(false, updatedByOther, "another user should not edit the comment")
        assertEquals(TEXT, textOf(commentId), "the comment should keep its text")

        signInAs("alice")
        val updatedByAuthor = postApi(Api.Talk.UpdateComment, UpdatedComment(commentId, galaxyId.value, "Alice's edit".toMarkdown())).toDataOrThrow()
        assertEquals(true, updatedByAuthor, "the author should edit the comment")
        assertEquals("Alice's edit", textOf(commentId), "the comment should hold the new text")
    }

    @Test
    fun `only the author deletes a comment, and one with replies stays as deleted`() = runApiTest {
        val starId = registerUser("alice")
        val galaxyId = server.seedGalaxy(starId)
        signInAs("alice")
        val parentId = postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, null, TEXT.toMarkdown())).toDataOrThrow()
        val leafId = postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, null, "A lone note".toMarkdown())).toDataOrThrow()

        registerUser("bob")
        signInAs("bob")
        val replyId = postApi(Api.Talk.CreateComment, NewComment(galaxyId.value, SpaceType.Galaxy, parentId, "A reply".toMarkdown())).toDataOrThrow()
        postApi(Api.Talk.DeleteComment, DeletedComment(parentId, galaxyId.value)).toProblemOrThrow()
        assertEquals(TEXT, textOf(parentId), "another user should not delete the comment")

        signInAs("alice")
        postApi(Api.Talk.DeleteComment, DeletedComment(parentId, galaxyId.value)).toDataOrThrow()
        postApi(Api.Talk.DeleteComment, DeletedComment(leafId, galaxyId.value)).toDataOrThrow()

        val comments = getApi(Api.Talk.ReadGalaxy, galaxyId).toDataOrThrow().associateBy { it.commentId }
        val parent = comments.getValue(parentId)
        assertTrue(parent.isDeleted, "a comment with replies should stay, marked deleted")
        assertEquals("", parent.text.value, "its text should be cleared")
        assertEquals(parentId, comments.getValue(replyId).parentId, "the reply should keep its place in the thread")
        assertFalse(leafId in comments, "a comment without replies should be gone")
    }

    private fun commentCount() = transaction { CommentTable.selectAll().count().toInt() }

    private fun textOf(commentId: CommentId) = transaction {
        CommentTable.selectAll().where { CommentTable.id.eq(commentId.value) }.single()[CommentTable.text].value
    }
}

private const val TEXT = "The fox den is open tonight."
