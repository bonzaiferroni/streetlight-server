package streetlight.server.routes

import kampfire.model.HttpProblem
import io.ktor.server.sse.heartbeat
import io.ktor.sse.ServerSentEvent
import kotlin.time.Duration.Companion.seconds
import io.ktor.server.plugins.ratelimit.rateLimit
import streetlight.server.plugins.RateLimits
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.sse.sse
import kampfire.model.Ok
import kampfire.model.toOutcome
import klutch.server.getApi
import klutch.server.postApi
import klutch.server.readParamOrNull
import koala.utility.jsonConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.serializer
import streetlight.model.Api
import streetlight.model.data.SpaceType
import streetlight.model.data.TalkMessage
import streetlight.model.data.TalkRequest
import streetlight.server.model.getIdentity
import klutch.server.authGate
import streetlight.model.data.toRecordId
import streetlight.server.model.ApiScope
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

fun ApiScope.serveTalk() {

    getApi(Api.Talk.ReadGalaxy, { it.toRecordId() }) {
        dao.talk.readGalaxyTalk(it.data).toOutcome()
    }

    getApi(Api.Talk.ReadHistory) {
        val spaceId = readParamOrNull(it.spaceId) ?: return@getApi null
        val spaceType = readParamOrNull(it.spaceType) ?: return@getApi null
        Ok(dao.talk.readComments(spaceId, spaceType))
    }

    val clientSpaces = ConcurrentHashMap<Uuid, TalkSpace>()
    val spaceLocks = Mutex() // use a per-key lock if traffic is heavy

    authGate(optional = true) {

        rateLimit(RateLimits.Connections) {
            sse(Api.Talk.Connect.path) {
                // keeps a quiet connection from being closed by nginx
                heartbeat {
                    period = 30.seconds
                    event = ServerSentEvent(comments = "ping")
                }

                val spaceId = call.parameters["id"]?.let { Uuid.parse(it) }
                val space = call.parameters["space"]?.let { SpaceType.from(it) }
                if (spaceId == null || space == null) {
                    call.respond(HttpStatusCode.BadRequest)
                    return@sse
                }

                val clientSpace = spaceLocks.withLock {
                    clientSpaces.getOrPut(spaceId) { TalkSpace(spaceId, space, dao) }
                }

                try {
                    clientSpace.addClient()
                    clientSpace.messageFlow.collect { message ->
                        send(message.encode())
                    }
                } finally {
                    spaceLocks.withLock {
                        val isEmpty = clientSpace.removeClient()
                        if (isEmpty) {
                            clientSpaces.remove(spaceId)
                        }
                    }
                }
            }
        }
    }

    authGate {
        rateLimit(RateLimits.Posting) {
            postApi(Api.Talk.CreateComment) {
                val identity = call.getIdentity()
                val comment = it.data
                val commentId = dao.talk.writeComment(comment, identity.callerId)
                // td: move off thread
                spaceLocks.withLock {
                    val space = clientSpaces[comment.spaceId] ?: return@withLock
                    space.sendNewComment(commentId, comment, identity)
                }
                Ok(commentId)
            }
        }

        postApi(Api.Talk.UpdateComment) {
            val identity = call.getIdentity()
            val comment = it.data
            val result = dao.talk.updateComment(comment, identity.callerId)
            // td: move off thread
            if (result) {
                spaceLocks.withLock {
                    val space = clientSpaces[comment.spaceId] ?: return@withLock
                    space.sendUpdatedComment(comment)
                }
            }

            Ok(result)
        }

        postApi(Api.Talk.DeleteComment) {
            val identity = call.getIdentity()
            val deleted = it.data
            val isKept = dao.talk.deleteComment(deleted.commentId, identity.callerId)
                ?: return@postApi HttpProblem.NotFound
            spaceLocks.withLock {
                clientSpaces[deleted.spaceId]?.sendDeletedComment(deleted.commentId, isKept)
            }
            Ok(true)
        }
    }
}

private fun String.decode(): TalkRequest = jsonConfig.decodeFromString(serializer(), this)
private fun TalkMessage.encode(): String = jsonConfig.encodeToString(serializer(), this)