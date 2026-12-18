package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import streetlight.server.plugins.RateLimits
import streetlight.server.service.checkImageAndStore
import streetlight.server.service.checkMediaAudio
import kampfire.api.toSlug
import kampfire.model.HttpProblem
import kampfire.model.Ok
import kampfire.model.toDataOr
import kampfire.model.toOutcome
import klutch.server.authGate
import klutch.server.getApi
import klutch.server.postApi
import streetlight.model.Api
import streetlight.model.data.toRecordId
import streetlight.server.db.tables.MediaTable
import streetlight.server.model.ApiScope
import streetlight.server.model.getIdentity

fun ApiScope.serveMedia() {

    authGate(optional = true) {
        getApi(Api.Medias.ReadMedia, { it.toSlug() }) {
            val slug = it.data
            Ok(dao.media.readMedia(slug) ?: return@getApi HttpProblem.NotFound)
        }

        getApi(Api.Medias.ReadSkillIds, { it.toRecordId() }) {
            Ok(dao.media.readSkillIds(it.data))
        }
    }

    authGate {
        rateLimit(RateLimits.Uploads) {
            postApi(Api.Medias.CreateMedia) { request ->
                val edit = request.data
                val identity = call.getIdentity()

                val image = checkImageAndStore(identity.callerId, edit.mediaId, edit.image, MediaTable)
                    .toDataOr { return@postApi it }
                val checked = checkMediaAudio(identity.callerId, edit.copy(image = image))
                    .toDataOr { return@postApi it }

                dao.media.create(checked, identity.callerId).toOutcome()
            }
        }

        rateLimit(RateLimits.Uploads) {
            postApi(Api.Medias.UpdateMedia) { request ->
                val edit = request.data
                val identity = call.getIdentity()
                val image = checkImageAndStore(identity.callerId, edit.mediaId, edit.image, MediaTable)
                    .toDataOr { return@postApi it }
                val checked = checkMediaAudio(identity.callerId, edit.copy(image = image))
                    .toDataOr { return@postApi it }

                dao.media.update(checked, identity.callerId).toOutcome()
            }
        }
    }
}