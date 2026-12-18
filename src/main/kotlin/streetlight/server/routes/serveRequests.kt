package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import kampfire.model.HttpProblem
import kampfire.model.toOutcome
import klutch.server.postApi
import streetlight.model.Api
import streetlight.server.model.*
import streetlight.server.plugins.RateLimits

fun ApiScope.serveRequests() {

    rateLimit(RateLimits.Submissions) {
        postApi(Api.RequestBox) {
            if (!it.data.isValid) return@postApi HttpProblem.BadRequest
            dao.request.createRequest(it.data)?.requestId.toOutcome()
        }
    }
}