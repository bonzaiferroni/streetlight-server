package streetlight.server.plugins

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import kotlin.time.Duration.Companion.seconds

/** Installs the rate limits of [RateLimits], or unlimited ones when [withLimits] is off. */
fun Application.configureRateLimits(withLimits: Boolean) {
    val limit = if (withLimits) 5 else Int.MAX_VALUE
    // a crowd may sign up from one address, as on a venue's wifi
    val signUpLimit = if (withLimits) 20 else Int.MAX_VALUE

    install(RateLimit) {
        register(RateLimits.Login) {
            rateLimiter(limit = limit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.SignUp) {
            rateLimiter(limit = signUpLimit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.AccountActions) {
            rateLimiter(limit = limit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.Submissions) {
            rateLimiter(limit = limit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
    }
}

object RateLimits {
    val Login = RateLimitName("login")
    val SignUp = RateLimitName("sign-up")
    val AccountActions = RateLimitName("account-actions")
    /** Rows anyone may store: feedback, bug reports and song requests. */
    val Submissions = RateLimitName("submissions")
}

private fun ApplicationCall.callerIp() = request.origin.remoteHost