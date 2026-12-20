package streetlight.server.integration

import kampfire.api.EmailAddress
import kampfire.api.Username
import kampfire.api.toMarkdown
import klutch.db.model.CallerId
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import streetlight.model.data.CommentId
import streetlight.model.data.EventEdit
import streetlight.model.data.GalaxyId
import streetlight.model.data.NewComment
import streetlight.model.data.SpaceType
import streetlight.model.data.StarId
import streetlight.server.DatabaseTest
import streetlight.server.TestServer
import streetlight.server.db.tables.StarTable
import streetlight.server.registerStar
import streetlight.server.seedGalaxy
import streetlight.server.seedLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class StarDeletionTest : DatabaseTest() {

    @Test
    fun `a deleted user's event and location stay and name nobody`() = runTest {
        with(server) {
            val userId = registerStar(Username("alice"), EmailAddress("alice@gmail.com"))
            val location = seedLocation(userId)
            val edit = EventEdit(
                title = "Open Mic Night",
                locationId = location.locationId,
                date = LocalDate(2030, 3, 14),
                startTime = LocalTime(19, 0),
                timeZoneId = "America/Denver",
                isHost = true,
            )
            val event = dao.event.createEvent(CallerId(userId.value), edit) ?: error("event was not created")
            assertEquals(Username("alice"), event.host)

            deleteStar(userId)

            val storedEvent = assertNotNull(dao.event.readEvent(event.eventId, null), "the event should stay")
            assertNull(storedEvent.host, "the event should not name its host")
            assertNull(storedEvent.scout, "the event should not name its scout")
            val storedLocation = assertNotNull(dao.location.readLocation(location.locationId, null), "the location should stay")
            assertNull(storedLocation.scout, "the location should not name its scout")
        }
    }

    @Test
    fun `a deleted user's comment goes, and the replies to it stay`() = runTest {
        with(server) {
            val userId = registerStar(Username("alice"), EmailAddress("alice@gmail.com"))
            val otherId = registerStar(Username("bob"), EmailAddress("bob@gmail.com"))
            val galaxyId = seedGalaxy(otherId)
            val commentId = writeComment(userId, galaxyId, null)
            val replyId = writeComment(otherId, galaxyId, commentId)

            deleteStar(userId)

            assertNull(dao.talk.readComment(commentId), "the comment should be gone")
            val reply = assertNotNull(dao.talk.readComment(replyId), "the reply should stay")
            assertNull(reply.parentId, "the reply should no longer point to the comment")
        }
    }

    private suspend fun TestServer.writeComment(starId: StarId, galaxyId: GalaxyId, parentId: CommentId?) =
        dao.talk.writeComment(
            NewComment(galaxyId.value, SpaceType.Galaxy, parentId, "Hello".toMarkdown()),
            CallerId(starId.value),
        )

    private fun deleteStar(starId: StarId) = transaction {
        StarTable.deleteWhere { StarTable.id.eq(starId.value) }
    }
}
