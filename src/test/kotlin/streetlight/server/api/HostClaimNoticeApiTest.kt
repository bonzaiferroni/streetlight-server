package streetlight.server.api

import kampfire.api.EmailAddress
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import streetlight.model.Api
import streetlight.model.data.EventEdit
import streetlight.model.data.LocationId
import streetlight.server.count
import streetlight.server.latestMail
import streetlight.server.locationEdit
import streetlight.server.seedLocation
import streetlight.server.toDataOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HostClaimNoticeApiTest : ApiTest() {

    @Test
    fun `a new claim on a location emails support with the claimant and the page`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        registerUser("bob")
        signInAs("bob")

        postApi(Api.Locations.UpdateLocation, claimOf(location.locationId)).toDataOrThrow()

        assertEquals(1, server.emailRouter.count(SUPPORT), "one claim should send one notice")
        val notice = server.latestMail(SUPPORT)
        assertTrue(location.name.orEmpty() in notice.subject, "the subject should name the location")
        assertTrue("bob claimed" in notice.textBody, "the notice should name the claimant")
        assertTrue(location.slug.value in notice.textBody, "the notice should link the location's page")
    }

    @Test
    fun `a host saving their location again sends no second notice`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAs("alice")
        postApi(Api.Locations.UpdateLocation, claimOf(location.locationId)).toDataOrThrow()

        postApi(Api.Locations.UpdateLocation, claimOf(location.locationId).copy(name = "The Fox Den, Renamed")).toDataOrThrow()

        assertEquals(1, server.emailRouter.count(SUPPORT), "only the first claim should send a notice")
    }

    @Test
    fun `an edit that claims nothing sends no notice`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAs("alice")

        postApi(Api.Locations.UpdateLocation, locationEdit(name = "Renamed Den").copy(locationId = location.locationId)).toDataOrThrow()

        assertEquals(0, server.emailRouter.count(SUPPORT), "an edit without a claim should send nothing")
    }

    @Test
    fun `an event created by its host emails support`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAs("alice")

        postApi(Api.Events.CreateEvent, eventEdit(location.locationId)).toDataOrThrow()

        assertEquals(1, server.emailRouter.count(SUPPORT), "the event's claim should send one notice")
        assertTrue("Open Mic Night" in server.latestMail(SUPPORT).subject, "the subject should name the event")
    }

    private fun claimOf(locationId: LocationId) = locationEdit().copy(locationId = locationId, isHost = true)

    private fun eventEdit(locationId: LocationId) = EventEdit(
        title = "Open Mic Night",
        locationId = locationId,
        date = LocalDate(2030, 3, 14),
        startTime = LocalTime(19, 0),
        endTime = LocalTime(21, 0),
        timeZoneId = "America/Denver",
        isHost = true,
    )
}

private val SUPPORT = EmailAddress("support@streetlight.ing")
