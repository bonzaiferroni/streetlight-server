package streetlight.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import kampfire.api.Password
import kampfire.model.AccountType
import kampfire.model.AuthProblem
import kampfire.model.Ok
import kampfire.model.Outcome
import kampfire.model.Url
import kampfire.model.toDataOr
import klutch.server.verifyPassword
import kotlinx.coroutines.CancellationException
import streetlight.model.data.StarId
import streetlight.server.db.dao.tryOutcome
import streetlight.server.model.DataScope

private val log = KotlinLogging.logger("AccountDeletionService")

/** Deletes the account of [starId] at their own request, with their [password] unless they are a guest. */
suspend fun DataScope.deleteAccountFromSession(starId: StarId, password: Password?): Outcome<Unit> = tryOutcome {
    val account = dao.star.readAccount(starId) ?: error("account not found")
    if (account.accountType != AccountType.Guest) {
        if (password == null) return@tryOutcome AuthProblem.PasswordRequired
        val passwordHash = dao.star.readPasswordHash(starId) ?: return@tryOutcome AuthProblem.InvalidPassword
        if (!verifyPassword(password, passwordHash)) return@tryOutcome AuthProblem.InvalidPassword
    }

    deleteAccount(starId)
}

/**
 * Carries out the deletion plan of [starId]: deletes the account and its agent, with what they shared and its files.
 * Public records stay and name nobody, as do the account's posts when its owner chose to leave them.
 */
suspend fun DataScope.deleteAccount(starId: StarId): Outcome<Unit> = tryOutcome {
    dao.star.readAgentId(starId)?.let { agentId ->
        deleteAccount(agentId).toDataOr { return@tryOutcome it }
    }

    val account = dao.star.readAccount(starId) ?: error("account not found")
    val images = dao.image.readStarImages(starId)
    val audios = dao.audio.readStarAudios(starId)

    transaction {
        val songIds = dao.song.readStarSongIds(starId)

        when (account.sweepPostsOnDelete) {
            true -> dao.talk.emptyRepliedComments(starId)
            false -> {
                dao.post.clearStar(starId)
                dao.talk.clearStar(starId)
                dao.media.clearStar(starId)
            }
        }
        dao.star.deleteStar(starId)
        dao.song.deleteUnusedSongs(songIds)
    }

    // a row is kept when its file could not be deleted, so the file can still be found
    images.filter { !dao.image.isImageUsed(it.imageId) }.forEach { record ->
        val urls = record.image.variants.orEmpty().map { it.url } + record.image.url
        if (deleteFiles(urls.distinct())) dao.image.delete(record.imageId)
    }
    audios.filter { !dao.audio.isAudioUsed(it.audioId) }.forEach { audio ->
        if (deleteFiles(listOf(audio.url))) dao.audio.delete(audio.audioId)
    }

    Ok(Unit)
}

/** Deletes the files at [urls] and returns whether every one is gone. */
private suspend fun DataScope.deleteFiles(urls: List<Url>) = urls.map { url ->
    try {
        client.blob.delete(url)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.error(e) { "Failed to delete the file $url" }
        false
    }
}.all { it }
