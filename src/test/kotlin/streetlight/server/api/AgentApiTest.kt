package streetlight.server.api

import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import kampfire.api.UserApi
import kampfire.api.Username
import kampfire.api.obfuscatePassword
import kampfire.model.AccountType
import kampfire.model.LoginRequest
import kampfire.model.Outcome
import kampfire.model.SignUpRequest
import kampfire.model.Token
import klutch.server.hashPassword
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.Api
import streetlight.model.data.Account
import streetlight.model.data.AgentKey
import streetlight.model.data.StarId
import streetlight.server.TestDefault
import streetlight.server.db.tables.StarTable
import streetlight.server.registerAdmin
import streetlight.server.service.readStarContent
import streetlight.server.toDataOrThrow
import streetlight.server.toProblemOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AgentApiTest : ApiTest() {

    @Test
    fun `an agent calls the API with the key its human was given`() = runApiTest {
        val humanId = signInAdmin()

        val agentKey = createAgent("helper")

        val agent = assertNotNull(agentRowOf("helper_agent"), "the agent should be stored")
        assertEquals(AccountType.Agent, agent.accountType)
        assertEquals(humanId, agent.humanId, "the agent should answer to the user who created it")
        assertEquals(agent.starId, readAccountWith(agentKey.key).toDataOrThrow().starId, "the key should act as the agent")
    }

    @Test
    fun `a user cannot have a second agent`() = runApiTest {
        signInAdmin()
        createAgent("helper")

        postApi(Api.Agents.Create, Username("another")).toProblemOrThrow()

        assertNull(agentRowOf("another_agent"), "no second agent should be stored")
    }

    @Test
    fun `a user who is not an admin cannot create an agent yet`() = runApiTest {
        registerUser("alice")
        signInAs("alice")

        postApi(Api.Agents.Create, Username("helper")).toProblemOrThrow()

        assertNull(agentRowOf("helper_agent"), "no agent should be stored")
    }

    @Test
    fun `an agent that is shut off is refused until it has a new key`() = runApiTest {
        signInAdmin()
        val firstKey = createAgent("helper").key

        postApi(Api.Agents.ShutOff).toDataOrThrow()
        readAccountWith(firstKey).toProblemOrThrow()
        assertEquals(false, getApi(Api.Agents.Read).toDataOrThrow()?.isActive, "the agent should show as shut off")

        val secondKey = postApi(Api.Agents.RenewKey).toDataOrThrow().key
        assertNotEquals(firstKey, secondKey)
        readAccountWith(secondKey).toDataOrThrow()
        readAccountWith(firstKey).toProblemOrThrow()
    }

    @Test
    fun `a new key replaces one that still works`() = runApiTest {
        signInAdmin()
        val firstKey = createAgent("helper").key

        val secondKey = postApi(Api.Agents.RenewKey).toDataOrThrow().key

        readAccountWith(firstKey).toProblemOrThrow()
        readAccountWith(secondKey).toDataOrThrow()
    }

    @Test
    fun `an agent cannot sign in with a password`() = runApiTest {
        signInAdmin()
        createAgent("helper")
        transaction {
            StarTable.update({ StarTable.username.eq("helper_agent") }) {
                it[passwordHash] = hashPassword(TestDefault.password).value
            }
        }

        val request = LoginRequest("helper_agent", isTemp = false, password = TestDefault.password.obfuscatePassword())
        postApi(UserApi.Login, request).toProblemOrThrow()
    }

    @Test
    fun `an agent is deleted with its human`() = runApiTest {
        val humanId = signInAdmin()
        val key = createAgent("helper").key

        transaction { StarTable.deleteWhere { StarTable.id.eq(humanId.value) } }

        assertNull(agentRowOf("helper_agent"), "the agent should be gone")
        readAccountWith(key).toProblemOrThrow()
    }

    @Test
    fun `the page of an agent names its human`() = runApiTest {
        signInAdmin()
        createAgent("helper")

        val content = assertNotNull(server.readStarContent(Username("helper_agent"), null))

        assertEquals(TestDefault.username, content.star.human)
    }

    @Test
    fun `a person cannot take a name reserved for agents or daemons`() = runApiTest {
        listOf("helper_agent", "Helper_AGENT", "sweeper_daemon").forEach { name ->
            postApi(UserApi.Create, guestRequest(name, AccountType.Guest)).toProblemOrThrow()
        }

        assertEquals(0, starCount(), "no account should be made")
    }

    @Test
    fun `signing up cannot make an agent or a daemon`() = runApiTest {
        listOf(AccountType.Agent, AccountType.Daemon).forEach { type ->
            postApi(UserApi.Create, guestRequest("alice", type)).toProblemOrThrow()
        }

        assertEquals(0, starCount(), "no account should be made")
    }

    private suspend fun ApiTestScope.signInAdmin(): StarId =
        server.registerAdmin().also { signInAs(TestDefault.username.value) }

    private suspend fun ApiTestScope.createAgent(name: String): AgentKey =
        postApi(Api.Agents.Create, Username(name)).toDataOrThrow()

    /** Reads the account that [key] acts as. */
    private suspend fun ApiTestScope.readAccountWith(key: Token): Outcome<Account> =
        cookielessHttp.get(Api.Stars.ReadAccount.path) { bearerAuth(key.value) }.toOutcome()

    private fun guestRequest(name: String, type: AccountType) =
        SignUpRequest(Username(name), null, null, type, stayLoggedIn = true)

    private fun agentRowOf(username: String) = transaction {
        StarTable.selectAll().where { StarTable.username.eq(username) }.singleOrNull()?.let {
            AgentRow(StarId(it[StarTable.id].value), it[StarTable.accountType], it[StarTable.humanId]?.let { id -> StarId(id.value) })
        }
    }

    private fun starCount() = transaction { StarTable.selectAll().count().toInt() }
}

private data class AgentRow(val starId: StarId, val accountType: AccountType, val humanId: StarId?)
