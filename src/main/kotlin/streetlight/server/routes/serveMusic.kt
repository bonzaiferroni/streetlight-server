package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import klutch.server.authGate
import klutch.server.getApi
import klutch.server.postApi
import streetlight.model.Api
import streetlight.model.data.toRecordId
import streetlight.server.model.ApiScope
import streetlight.server.model.getIdentity
import streetlight.server.plugins.RateLimits
import streetlight.server.service.readMusicShare
import streetlight.server.service.shareMusic

fun ApiScope.serveMusic() {
    getApi(Api.Musics.Read, { it.toRecordId() }) {
        readMusicShare(it.data)
    }

    authGate {
        rateLimit(RateLimits.Uploads) {
            postApi(Api.Musics.Share) {
                shareMusic(call.getIdentity().callerId, it.data)
            }
        }
    }
}
