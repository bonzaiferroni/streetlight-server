@file:OptIn(ExperimentalSerializationApi::class)

package streetlight.server.routes

import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receiveMultipart
import io.ktor.server.routing.post
import io.ktor.utils.io.readRemaining
import streetlight.model.data.ImageTarget
import kampfire.model.Ok
import kampfire.model.toDataOr
import kampfire.model.toOutcome
import klutch.server.apiResponse
import streetlight.model.Api
import streetlight.server.model.*
import streetlight.server.plugins.RateLimits
import klutch.server.authGate
import klutch.server.getApi
import klutch.server.postApi
import koala.Image
import kotlinx.io.readByteArray
import streetlight.server.service.ImageProblem
import streetlight.server.service.MAX_IMAGE_BYTES
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import streetlight.server.service.editSkill
import streetlight.server.service.encodeImageAndStore
import streetlight.server.service.encodeAudioAndStore
import streetlight.server.service.MAX_AUDIO_BYTES

fun ApiScope.serveUserHub() {
    authGate {
        getApi(Api.Users.Files) {
            error("not implemented")
//            val userId = getUserId()
//            app.dao.userFile.readUserFiles(userId, 100).map { it.url }
        }

        getApi(Api.Users.Skills) { _ ->
            val userId = call.getIdentity().callerId
            dao.skill.readUserSkills(userId).toOutcome()
        }

        rateLimit(RateLimits.Uploads) {
            postApi(Api.Users.EditSkill) {
                editSkill(call.getIdentity().callerId, it.data)
            }
        }

        postApi(Api.Users.UploadAvatar) {
            error("not implemented")
//            val bytes = it.data
//            val userId = getUserId()
            // saveBytesAsThumb(bytes, "${userId.value}_avatar", userId)
        }
    }

    rateLimit(RateLimits.Uploads) {
        authGate {
            post(Api.Users.UploadImage.path) {
                val userId = call.getIdentity().callerId
                var meta: Image? = null
                var target: ImageTarget? = null
                var bytes: ByteArray? = null

                call.receiveMultipart(formFieldLimit = 16 * 1024 * 1024).forEachPart { part ->
                    when (part) {
                        is PartData.FormItem -> when (part.name) {
                            "metadata" -> meta = Json.decodeFromString(part.value)
                            "target" -> target = ImageTarget.valueOf(part.value)
                        }
                        is PartData.FileItem -> bytes = part.provider().readRemaining(MAX_IMAGE_BYTES + 1L).readByteArray()
                        else -> {}
                    }
                    part.release()
                }

                apiResponse {
                    if ((bytes?.size ?: 0) > MAX_IMAGE_BYTES) return@apiResponse ImageProblem.TooLarge
                    val image = encodeImageAndStore(
                        bytes = bytes ?: error("bytes not found"),
                        callerId = userId,
                        target = target ?: error("target not found"),
                        meta = meta
                    ).toDataOr { return@apiResponse it }
                    Ok(image)
                }
            }

            post(Api.Users.UploadAudio.path) {
                val callerId = call.getIdentity().callerId
                var name: String? = null
                var bytes: ByteArray? = null

                call.receiveMultipart(formFieldLimit = MAX_AUDIO_BYTES + 1L).forEachPart { part ->
                    when (part) {
                        is PartData.FormItem -> if (part.name == "name") name = part.value
                        is PartData.FileItem -> bytes = part.provider().readRemaining(MAX_AUDIO_BYTES + 1L).readByteArray()
                        else -> {}
                    }
                    part.release()
                }

                apiResponse {
                    encodeAudioAndStore(
                        bytes = bytes ?: error("bytes not found"),
                        callerId = callerId,
                        name = name,
                    )
                }
            }
        }
    }
}
