package streetlight.server.api

import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kampfire.api.toMarkdown
import kampfire.model.HttpProblem
import kampfire.model.Outcome
import streetlight.model.Api
import streetlight.model.data.FeedbackEdit
import streetlight.model.data.Platform
import streetlight.server.buildTestServer
import streetlight.server.model.ServerConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RateLimitTest : ApiTest() {

    private suspend fun ApiTestScope.sendFeedback(address: String): Outcome<Unit> =
        http.post(Api.Feedback.Create.path) {
            header("X-Forwarded-For", address)
            contentType(ContentType.Application.Json)
            setBody(FeedbackEdit(text = "Love the map.".toMarkdown(), platform = Platform.Web))
        }.toOutcome()

    @Test
    fun `a sixth feedback in a minute is refused, and another address still gets through`() {
        server = buildTestServer(
            serverConfig = ServerConfig(
                withMetrics = false,
                withDatabase = false,
                withTransit = false,
                withRateLimits = true,
            )
        )
        runApiTest {
            repeat(5) { assertTrue(sendFeedback("203.0.113.1").isOk, "the first five should be stored") }
            assertEquals(HttpProblem.TooManyRequests, sendFeedback("203.0.113.1"))
            assertTrue(sendFeedback("203.0.113.2").isOk, "another address keeps its own limit")
        }
    }
}
