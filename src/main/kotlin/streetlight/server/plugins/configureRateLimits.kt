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
    val uploadLimit = if (withLimits) 30 else Int.MAX_VALUE
    val paymentLimit = if (withLimits) 10 else Int.MAX_VALUE
    // searches as the city field is typed in, half a second apart at most
    val searchLimit = if (withLimits) 30 else Int.MAX_VALUE
    val postingLimit = if (withLimits) 20 else Int.MAX_VALUE
    val connectionLimit = if (withLimits) 30 else Int.MAX_VALUE
    val rollLimit = if (withLimits) 60 else Int.MAX_VALUE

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
        register(RateLimits.Uploads) {
            rateLimiter(limit = uploadLimit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.Payments) {
            rateLimiter(limit = paymentLimit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.CitySearch) {
            rateLimiter(limit = searchLimit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.Posting) {
            rateLimiter(limit = postingLimit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.Connections) {
            rateLimiter(limit = connectionLimit, refillPeriod = 60.seconds)
            requestKey { call -> call.callerIp() }
        }
        register(RateLimits.UsernameRolls) {
            rateLimiter(limit = rollLimit, refillPeriod = 60.seconds)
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
    /** Image and audio uploads, each encoded on arrival. */
    val Uploads = RateLimitName("uploads")
    /** Calls that reach the payment provider. */
    val Payments = RateLimitName("payments")
    /** City search, open to anyone, which may ask OpenStreetMap and store the cities it finds. */
    val CitySearch = RateLimitName("city-search")
    /** Messages, comments and posts, each of which reaches other people. */
    val Posting = RateLimitName("posting")
    /** Connections held open: Talk, Omni and Spirit Vision, counted as they are opened. */
    val Connections = RateLimitName("connections")
    /** Username rolls, open to anyone, each checked against taken names. */
    val UsernameRolls = RateLimitName("username-rolls")
}

private fun ApplicationCall.callerIp() = request.origin.remoteHost