package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import kampfire.model.HttpProblem
import kampfire.model.Ok
import kampfire.model.toOutcome
import klutch.server.authGate
import klutch.server.getApi
import klutch.server.postApi
import streetlight.model.Api
import streetlight.server.model.ApiScope
import streetlight.server.model.getIdentity
import streetlight.server.plugins.RateLimits
import streetlight.server.utils.starId
import kotlin.time.Clock

fun ApiScope.serveFlags() {
    getApi(Api.Flags.ReadPolicies) {
        dao.policy.readReportable().toOutcome()
    }

    authGate {
        rateLimit(RateLimits.Submissions) {
            postApi(Api.Flags.Create) {
                val newFlag = it.data
                if (!newFlag.isValid) return@postApi HttpProblem.BadRequest
                val recordId = newFlag.recordId
                    ?: newFlag.username?.let { username -> dao.star.readIdByUsername(username)?.value }
                    ?: return@postApi HttpProblem.NotFound
                dao.flag.upsertFlag(call.getIdentity().starId, recordId, newFlag, Clock.System.now())
                Ok(Unit)
            }
        }

        getApi(Api.Flags.ReadOpen) {
            call.requireAdminIdentity()
            dao.flag.readOpen().toOutcome()
        }

        postApi(Api.Flags.Resolve) {
            call.requireAdminIdentity()
            if (dao.flag.resolve(it.data, Clock.System.now())) Ok(Unit) else HttpProblem.NotFound
        }
    }
}
