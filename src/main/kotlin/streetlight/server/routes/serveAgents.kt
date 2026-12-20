package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import kampfire.model.Ok
import klutch.db.services.SessionService
import klutch.server.authGate
import klutch.server.getApi
import klutch.server.postApi
import klutch.server.provide
import streetlight.model.Api
import streetlight.server.model.ApiScope
import streetlight.server.model.getIdentity
import streetlight.server.plugins.RateLimits
import streetlight.server.service.createAgent
import streetlight.server.service.renewAgentKey
import streetlight.server.service.shutOffAgent
import streetlight.server.utils.starId

fun ApiScope.serveAgents() {
    val service = provide<SessionService>()

    authGate {
        getApi(Api.Agents.Read) {
            Ok(dao.star.readAgentStatus(call.getIdentity().starId))
        }

        postApi(Api.Agents.ShutOff) {
            shutOffAgent(call.getIdentity().starId, service)
        }

        rateLimit(RateLimits.SignUp) {
            postApi(Api.Agents.Create) {
                createAgent(call.getIdentity(), it.data, service)
            }

            postApi(Api.Agents.RenewKey) {
                renewAgentKey(call.getIdentity().starId, service)
            }
        }
    }
}
