package streetlight.server.db

import io.github.oshai.kotlinlogging.KotlinLogging
import kampfire.api.Username
import kampfire.api.toMarkdown
import kampfire.model.AccountType
import kampfire.model.SignUpRequest
import kampfire.model.UserSeed
import klutch.db.model.CallerId
import klutch.db.services.SessionService
import klutch.server.provide
import streetlight.model.data.toEdit
import streetlight.server.model.ServerScope

private val console = KotlinLogging.logger(::initDaemons.name)

/** The username of each daemon that posts to the site. */
object DaemonName {
    val Crawler = Username("crawler_daemon")
}

/**
 * Creates the identity of each daemon that has none, with no password and no roles, and writes the description on its
 * page, since nobody can sign in to edit it.
 */
suspend fun initDaemons(server: ServerScope) {
    val service = server.provide<SessionService>()

    mapOf(DaemonName.Crawler to crawlerDescription).forEach { (username, description) ->
        if (!service.checkUsernameExists(username)) {
            console.info { "Initializing daemon: $username" }
            service.createUserRecord(daemonSeedOf(username))
        }

        val starId = server.dao.star.readIdByUsername(username)
        val star = starId?.let { server.dao.star.readStar(it) }
        if (starId == null || star?.accountType != AccountType.Daemon) {
            console.error { "The name of the daemon $username is taken by another account" }
            return@forEach
        }

        val callerId = CallerId(starId.value)
        val edit = star.toEdit(server.dao.star.readDesign(callerId))
        server.dao.star.updateProfile(callerId, edit.copy(description = description.toMarkdown()))
    }
}

private fun daemonSeedOf(username: Username) = UserSeed(
    request = SignUpRequest(
        username = username,
        password = null,
        email = null,
        accountType = AccountType.Daemon,
        stayLoggedIn = false,
    ),
    passwordHash = null,
    roles = emptySet(),
    accountType = AccountType.Daemon,
    guestToken = null,
)

//language="MD"
private val crawlerDescription = """
The crawler is a daemon, a program that gathers events published around the web so people can find what is happening in their neighborhood.

It reads each events page about once a day, follows its **robots.txt**, and links every event back to its source. It can make mistakes, so please check the source for updates.

Anyone signed in can correct an event it posted. If you run a place it reads, add it to Streetlight as its host and choose how much is gathered, or turn it off.
""".trim()
