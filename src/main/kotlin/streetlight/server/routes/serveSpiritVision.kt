package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import streetlight.server.plugins.RateLimits
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kampfire.model.GeoPoint
import kampfire.model.distanceTo
import kampfire.model.kilometers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import streetlight.model.Api
import streetlight.model.data.Spirit
import streetlight.model.data.SpiritFrame
import streetlight.model.data.SpiritId
import streetlight.server.model.ApiScope
import java.util.concurrent.ConcurrentHashMap

fun ApiScope.serveSpiritVision() {
    val connections = LinkedHashSet<SpiritConnection>()
    val connectionsMutex = Mutex()

    rateLimit(RateLimits.Connections) {
        webSocket(Api.Posts.SpiritVision.path) {
            var connection: SpiritConnection? = null

            suspend fun gatherRecipients(pos: GeoPoint): List<SpiritConnection> {
                return connectionsMutex.withLock {
                    connections.asSequence()
                        .filter { it !== connection }
                        .filter { it.spirit.position.distanceTo(pos) <= 50.kilometers }
                        .toList()
                }
            }

            suspend fun moveSpirit(pos: GeoPoint) {
                val connection = connection ?: return
                connection.spirit = connection.spirit.copy(position = pos)

                val recipients = gatherRecipients(pos)
                val kindred = connection.kindred
                val spirit = connection.spirit

                val deltaText = SpiritFrame.Position(spirit.spiritId, pos).encode()
                var initialText: String? = null

                recipients.forEach { recipient ->
                    val otherSpirit = recipient.spirit

                    if (kindred.add(otherSpirit.spiritId)) {
                        // introduce clients to each other
                        val payload = initialText ?: SpiritFrame.Initial(spirit).encode()
                            .also { initialText = it }
                        val otherPayload = SpiritFrame.Initial(otherSpirit).encode()
                        recipient.kindred.add(spirit.spiritId)

                        launch {
                            recipient.session.trySend(payload)
                        }
                        launch {
                            connection.session.trySend(otherPayload)
                        }
                    } else {
                        launch {
                            recipient.session.trySend(deltaText)
                        }
                    }
                }
            }

            try {
                for (frame in incoming) {
                    val text = (frame as? Frame.Text)?.readText() ?: continue

                    val msg = try {
                        text.decode()
                    } catch (e: Exception) {
                        close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Bad message JSON"))
                        return@webSocket
                    }

                    when (msg) {
                        is SpiritFrame.Initial -> {
                            if (connection != null) {
                                close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Already initialized"))
                                return@webSocket
                            }

                            connection = SpiritConnection(this, msg.spirit)

                            connectionsMutex.withLock {
                                connections.add(connection)
                            }

                            console.info { "Spirit connected: ${msg.spirit.name} (${msg.spirit.spiritId.value})" }
                            moveSpirit(msg.spirit.position)
                        }
                        is SpiritFrame.Position -> {
                            moveSpirit(msg.pos)
                        }
                    }
                }
            } catch (e: Exception) {
                console.error(e) {"Error in serveMap websocket" }
            } finally {
                val conn = connection
                if (conn != null) {
                    connectionsMutex.withLock {
                        connections.remove(conn)
                    }
                    console.error { "Spirit disconnected: ${conn.spirit.name}" }
                }
            }
        }
    }
}

private class SpiritConnection(
    val session: DefaultWebSocketServerSession,
    var spirit: Spirit,
) {
    val kindred: MutableSet<SpiritId> = ConcurrentHashMap.newKeySet()
}

private suspend fun DefaultWebSocketServerSession.trySend(text: String) = try {
    send(text)
} catch (_: Exception) {
    // nothing yet
}

private fun SpiritFrame.encode() = Json.encodeToString<SpiritFrame>(this)
private fun String.decode() = Json.decodeFromString<SpiritFrame>(this)

private val console = KotlinLogging.logger(ApiScope::servePosts.name)