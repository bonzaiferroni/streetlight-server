package streetlight.server.model

import kampfire.model.Url

/** Holds the urls of stored [files]. A file for which [canDelete] is false stays, as when the store is down. */
class TestBlobClient(private val canDelete: (Url) -> Boolean = { true }): BlobClient {

    val files = mutableSetOf<Url>()

    override suspend fun put(
        bytes: ByteArray,
        filename: String,
        contentType: String
    ): Url? {
        TODO("Not yet implemented")
    }

    override suspend fun delete(url: Url): Boolean {
        if (!canDelete(url)) return false
        files.remove(url)
        return true
    }
}
