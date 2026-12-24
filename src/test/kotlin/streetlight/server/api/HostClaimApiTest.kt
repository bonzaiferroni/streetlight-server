package streetlight.server.api

import kampfire.api.Username
import kampfire.model.AccountType
import kampfire.model.SignUpRequest
import klutch.server.generateToken
import klutch.utils.eq
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import streetlight.model.Api
import streetlight.model.data.ClaimType
import streetlight.model.data.EventEdit
import streetlight.model.data.LocationId
import streetlight.model.data.StarId
import streetlight.server.db.tables.EventTable
import streetlight.server.db.tables.LocationTable
import streetlight.server.locationEdit
import streetlight.server.registerAdmin
import streetlight.server.seedLocation
import streetlight.server.toDataOrThrow
import streetlight.server.toProblemOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HostClaimApiTest : ApiTest() {

    @Test
    fun `a guest cannot claim a location that has no host`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAsGuest("casey")

        val edit = locationEdit(name = "Closed for good").copy(locationId = location.locationId, isHost = true)
        postApi(Api.Locations.UpdateLocation, edit).toProblemOrThrow()

        assertNull(hostOf(location.locationId), "the location should keep no host")
        assertEquals(location.name, nameOf(location.locationId), "the refused claim should change nothing")
    }

    @Test
    fun `a guest cannot create a location as its host`() = runApiTest {
        server.seedLocation(registerUser("alice"))
        signInAsGuest("casey")

        postApi(Api.Locations.CreateLocation, locationEdit(name = "Casey's Corner").copy(isHost = true)).toProblemOrThrow()

        assertEquals(1, locationCount(), "the refused claim should create no location")
    }

    @Test
    fun `a guest cannot create an event as its host`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAsGuest("casey")

        postApi(Api.Events.CreateEvent, eventEdit(location.locationId, isHost = true)).toProblemOrThrow()

        assertEquals(0, eventCount(), "the refused claim should create no event")
    }

    @Test
    fun `a registered user claims a location that has no host`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        val bobId = registerUser("bob")
        signInAs("bob")

        postApi(Api.Locations.UpdateLocation, locationEdit().copy(locationId = location.locationId, isHost = true)).toDataOrThrow()

        assertEquals(bobId, hostOf(location.locationId), "the claimant should host the location")
        assertNotNull(hostedAtOf(location.locationId), "the claim should be dated")
    }

    @Test
    fun `a host saving their location again keeps when it was claimed`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAs("alice")
        val claim = locationEdit().copy(locationId = location.locationId, isHost = true)
        postApi(Api.Locations.UpdateLocation, claim).toDataOrThrow()
        val claimedAt = assertNotNull(hostedAtOf(location.locationId), "the claim should be dated")

        postApi(Api.Locations.UpdateLocation, claim.copy(name = "The Fox Den, Renamed")).toDataOrThrow()

        assertEquals(claimedAt, hostedAtOf(location.locationId), "a host's own save should not move the claim's date")
    }

    @Test
    fun `an admin reads every host claim, newest first`() = runApiTest {
        val location = server.seedLocation(registerUser("alice"))
        signInAs("alice")
        postApi(Api.Locations.UpdateLocation, locationEdit().copy(locationId = location.locationId, isHost = true)).toDataOrThrow()
        postApi(Api.Events.CreateEvent, eventEdit(location.locationId, isHost = true)).toDataOrThrow()

        server.registerAdmin(ADMIN_USERNAME)
        signInAs(ADMIN_USERNAME.value)
        val claims = getApi(Api.HostClaims).toDataOrThrow()

        assertEquals(listOf(ClaimType.Event, ClaimType.Location), claims.map { it.claimType }, "the later claim should come first")
        assertEquals(setOf("alice"), claims.map { it.host.value }.toSet(), "each claim should name its host")
    }

    @Test
    fun `a user who is not an admin cannot read the host claims`() = runApiTest {
        registerUser("alice")
        signInAs("alice")

        getApi(Api.HostClaims).toProblemOrThrow()
    }

    private suspend fun ApiTestScope.signInAsGuest(name: String) {
        val request = SignUpRequest(Username(name), null, null, AccountType.Guest, stayLoggedIn = true)
        val guestId = server.authorizer.createGuestUser(request, generateToken()).toDataOrThrow()
        signIn(server.authorizer.authorizeNewAccount(guestId, stayLoggedIn = true))
    }

    private fun eventEdit(locationId: LocationId, isHost: Boolean? = null) = EventEdit(
        title = "Open Mic Night",
        locationId = locationId,
        date = LocalDate(2030, 3, 14),
        startTime = LocalTime(19, 0),
        endTime = LocalTime(21, 0),
        timeZoneId = "America/Denver",
        isHost = isHost,
    )

    private fun hostOf(locationId: LocationId) = transaction {
        LocationTable.selectAll().where { LocationTable.id.eq(locationId) }.single()[LocationTable.hostId]?.value?.let(::StarId)
    }

    private fun hostedAtOf(locationId: LocationId) = transaction {
        LocationTable.selectAll().where { LocationTable.id.eq(locationId) }.single()[LocationTable.hostedAt]
    }

    private fun nameOf(locationId: LocationId) = transaction {
        LocationTable.selectAll().where { LocationTable.id.eq(locationId) }.single()[LocationTable.name]
    }

    private fun locationCount() = transaction { LocationTable.selectAll().count().toInt() }

    private fun eventCount() = transaction { EventTable.selectAll().count().toInt() }
}

private val ADMIN_USERNAME = Username("admin1")
