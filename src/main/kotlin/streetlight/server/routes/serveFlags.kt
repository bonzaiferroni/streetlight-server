package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import kampfire.model.HttpProblem
import kampfire.model.Ok
import klutch.server.authGate
import klutch.server.postApi
import streetlight.model.Api
import streetlight.server.model.ApiScope
import streetlight.server.model.getIdentity
import streetlight.server.plugins.RateLimits
import streetlight.server.utils.starId
import kotlin.time.Clock

fun ApiScope.serveFlags() {
    authGate {
        rateLimit(RateLimits.Submissions) {
            postApi(Api.Flags.Create) {
                if (!it.data.isValid) return@postApi HttpProblem.BadRequest
                dao.flag.upsertFlag(call.getIdentity().starId, it.data, Clock.System.now())
                Ok(Unit)
            }
        }
    }
}
