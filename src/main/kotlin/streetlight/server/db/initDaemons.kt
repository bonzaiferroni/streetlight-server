package streetlight.server.db

import io.github.oshai.kotlinlogging.KotlinLogging
import kampfire.api.Username
import kampfire.model.AccountType
import kampfire.model.SignUpRequest
import kampfire.model.UserSeed
import klutch.db.services.SessionService
import klutch.server.ProviderScope
import klutch.server.provide

private val console = KotlinLogging.logger(::initDaemons.name)

/** The username of each daemon that posts to the site. */
object DaemonName {
    val Crawler = Username("crawler")
}

/** Creates the star of each daemon that has none, with no password and no roles. */
suspend fun initDaemons(provider: ProviderScope) {
    val service = provider.provide<SessionService>()

    listOf(DaemonName.Crawler).forEach { username ->
        if (service.checkUsernameExists(username)) return@forEach

        console.info { "Initializing daemon: $username" }
        val request = SignUpRequest(
            username = username,
            password = null,
            email = null,
            accountType = AccountType.Daemon,
            stayLoggedIn = false,
        )
        service.createUserRecord(
            UserSeed(
                request = request,
                passwordHash = null,
                roles = emptySet(),
                accountType = AccountType.Daemon,
                guestToken = null,
            )
        )
    }
}
