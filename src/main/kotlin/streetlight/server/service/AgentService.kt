package streetlight.server.service

import kampfire.api.Username
import kampfire.api.toValidOutcome
import kampfire.model.AccountType
import kampfire.model.Ok
import kampfire.model.Outcome
import kampfire.model.Problem
import kampfire.model.SignUpRequest
import kampfire.model.UserRole
import kampfire.model.UserSeed
import kampfire.model.toDataOr
import klutch.db.model.Identity
import klutch.db.services.SessionService
import klutch.server.TOKEN_DEFAULT_TTL
import klutch.server.generateToken
import klutch.server.hashToken
import streetlight.model.data.AgentKey
import streetlight.model.data.StarId
import streetlight.server.model.DaoScope
import streetlight.server.utils.starId
import kotlin.time.Clock

/**
 * Creates the one agent of [human], who is responsible for it, and returns its first key. The agent is named [name]
 * with the ending of an agent added. Fails unless the human is a registered user without an agent, and for now an admin.
 */
suspend fun DaoScope.createAgent(human: Identity, name: Username, service: SessionService): Outcome<AgentKey> {
    if (!human.isAdmin) return AgentProblem.ComingSoon
    if (human.accountType != AccountType.Registered) return AgentProblem.NotRegistered
    if (dao.star.readAgentId(human.starId) != null) return AgentProblem.AlreadyCreated

    val validName = name.toValidOutcome().toDataOr { return it }
    val username = Username(validName.value + Username.AGENT_ENDING)
    if (username.value.length > Username.MAX_LENGTH) return AgentProblem.NameTooLong
    if (service.checkUsernameExists(username)) return AgentProblem.NameTaken

    val agentId = service.createUserRecord(
        UserSeed(
            request = SignUpRequest(
                username = username,
                password = null,
                email = null,
                accountType = AccountType.Agent,
                stayLoggedIn = true,
            ),
            passwordHash = null,
            roles = setOf(UserRole.User),
            accountType = AccountType.Agent,
            guestToken = null,
            humanId = human.starId,
        )
    )
    return Ok(AgentKey(username, createAgentSession(StarId(agentId.value), service)))
}

/** Gives the agent of [humanId] a new key. The last one stops working. */
suspend fun DaoScope.renewAgentKey(humanId: StarId, service: SessionService): Outcome<AgentKey> {
    val agentId = dao.star.readAgentId(humanId) ?: return AgentProblem.NotFound
    val status = dao.star.readAgentStatus(humanId) ?: return AgentProblem.NotFound

    service.deleteSessions(agentId, null)
    return Ok(AgentKey(status.username, createAgentSession(agentId, service)))
}

/** Shuts off the agent of [humanId] at once, until it is given a new key. */
suspend fun DaoScope.shutOffAgent(humanId: StarId, service: SessionService): Outcome<Unit> {
    val agentId = dao.star.readAgentId(humanId) ?: return AgentProblem.NotFound

    service.deleteSessions(agentId, null)
    return Ok(Unit)
}

/** Creates the session of [agentId] and returns its token, which is the agent's key. */
private suspend fun createAgentSession(agentId: StarId, service: SessionService) = generateToken().also { token ->
    service.createSession(agentId, hashToken(token), TOKEN_DEFAULT_TTL, Clock.System.now() + TOKEN_DEFAULT_TTL)
}

/** Problems of creating and keeping an agent. */
object AgentProblem {
    val ComingSoon = Problem("Agent accounts are coming soon.")
    val NotRegistered = Problem("Only a registered user can create an agent.")
    val AlreadyCreated = Problem("You already have an agent.")
    val NotFound = Problem("You don't have an agent.")
    val NameTaken = Problem("That username is unavailable.")
    val NameTooLong = Problem(
        "An agent's name can have up to ${Username.MAX_LENGTH - Username.AGENT_ENDING.length} characters " +
            "before ${Username.AGENT_ENDING}."
    )
}
