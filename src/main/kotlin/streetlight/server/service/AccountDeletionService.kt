package streetlight.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import kampfire.model.Ok
import kampfire.model.Outcome
import kampfire.model.Url
import kampfire.model.toDataOr
import kotlinx.coroutines.CancellationException
import streetlight.model.data.StarId
import streetlight.server.db.dao.tryOutcome
import streetlight.server.model.DataScope

private val log = KotlinLogging.logger("AccountDeletionService")

/**
 * Carries out the deletion plan of [starId]: deletes the account and its agent, with what they shared and its files.
 * Public records stay and name nobody, as do the account's posts when its owner chose to leave them.
 */
suspend fun DataScope.deleteAccount(starId: StarId): Outcome<Unit> = tryOutcome {
    dao.star.readAgentId(starId)?.let { agentId ->
        deleteAccount(agentId).toDataOr { return@tryOutcome it }
    }

    val files = dao.accountDeletion.deleteStar(starId)

    // a row is kept when its file could not be deleted, so the file can still be found
    files.images.forEach { record ->
        val urls = record.image.variants.orEmpty().map { it.url } + record.image.url
        if (deleteFiles(urls.distinct())) dao.image.delete(record.imageId)
    }
    files.audios.forEach { audio ->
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
