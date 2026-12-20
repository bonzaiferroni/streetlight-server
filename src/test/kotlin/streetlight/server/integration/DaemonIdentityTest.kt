package streetlight.server.integration

import kampfire.api.EmailAddress
import kampfire.api.Slug
import kampfire.api.Username
import kampfire.model.AccountType
import klutch.db.model.CallerId
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import streetlight.model.data.EventEdit
import streetlight.model.data.EventLocation
import streetlight.model.data.LocationId
import streetlight.server.DatabaseTest
import streetlight.server.TestServer
import streetlight.server.db.DaemonName
import streetlight.server.db.initDaemons
import streetlight.server.db.tables.EditLogTable
import streetlight.server.db.tables.StarTable
import streetlight.server.locationEdit
import streetlight.server.registerStar
import streetlight.server.seedCity
import streetlight.server.seedLocation
import streetlight.server.service.createEvent
import streetlight.server.service.createLocation
import streetlight.server.toDataOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DaemonIdentityTest : DatabaseTest() {

    @Test
    fun `the crawler has one account, with no password, however often the server starts`() = runTest {
        with(server) {
            initDaemons(this)
            initDaemons(this)

            val rows = transaction {
                StarTable.selectAll().where { StarTable.accountType.eq(AccountType.Daemon) }
                    .map { it[StarTable.username] to it[StarTable.passwordHash] }
            }
            assertEquals(listOf(DaemonName.Crawler.value to null), rows)
            assertNotNull(dao.star.readStar(DaemonName.Crawler, null)?.description, "its page should describe it")
        }
    }

    @Test
    fun `an event the crawler posts names it as scout and has no host`() = runTest {
        with(server) {
            val crawlerId = raiseCrawler()
            val location = seedLocation(registerStar())

            val event = createEvent(crawlerId, eventEdit(location.locationId), isImageRequired = false).toDataOrThrow()

            val stored = readEvent(event.slug.value)
            assertEquals(DaemonName.Crawler, stored.scout)
            assertNull(stored.host, "the crawler should not host the event")
        }
    }

    @Test
    fun `a user may edit an event the crawler posted, and the crawler stays its scout`() = runTest {
        with(server) {
            val crawlerId = raiseCrawler()
            val userId = registerStar()
            val location = seedLocation(userId)
            val event = createEvent(crawlerId, eventEdit(location.locationId), isImageRequired = false).toDataOrThrow()

            dao.event.updateEvent(event.eventId, CallerId(userId.value), eventEdit(location.locationId, "Corrected"))

            val stored = assertNotNull(dao.event.readEvent(event.eventId, null))
            assertEquals("Corrected", stored.title, "the edit should apply")
            assertEquals(DaemonName.Crawler, stored.scout, "the edit should not change who posted the event")
        }
    }

    @Test
    fun `an event posted by a user who does not host it names them as scout only`() = runTest {
        with(server) {
            val userId = registerStar(Username("alice"), EmailAddress("alice@gmail.com"))
            val location = seedLocation(userId)

            val event = createEvent(CallerId(userId.value), eventEdit(location.locationId), isImageRequired = false).toDataOrThrow()

            val stored = readEvent(event.slug.value)
            assertEquals(Username("alice"), stored.scout)
            assertNull(stored.host)
        }
    }

    @Test
    fun `a location the crawler creates names it as scout, has no host, and is logged`() = runTest {
        with(server) {
            seedCity()
            val crawlerId = raiseCrawler()

            val location = createLocation(crawlerId, locationEdit("Mercury Cafe"), isImageRequired = false).toDataOrThrow()

            val stored = assertNotNull(dao.location.readLocation(location.locationId, null))
            assertEquals(DaemonName.Crawler, stored.scout)
            assertNull(stored.host, "the crawler should not host the location")
            assertEquals(1, transaction { EditLogTable.selectAll().count().toInt() }, "the creation should be logged")
        }
    }

    private suspend fun TestServer.raiseCrawler(): CallerId {
        initDaemons(this)
        val starId = assertNotNull(dao.star.readIdByUsername(DaemonName.Crawler), "the crawler should be stored")
        return CallerId(starId.value)
    }

    private suspend fun TestServer.readEvent(slug: String): EventLocation =
        assertNotNull(dao.event.readEventLocationBySlug(Slug(slug), null), "the event should be stored")

    private fun eventEdit(locationId: LocationId, title: String = "Open Mic Night") = EventEdit(
        title = title,
        locationId = locationId,
        date = LocalDate(2030, 3, 14),
        startTime = LocalTime(19, 0),
        endTime = LocalTime(21, 0),
        timeZoneId = "America/Denver",
    )
}
