package streetlight.server.external

import io.github.oshai.kotlinlogging.KotlinLogging
import streetlight.server.model.Email
import streetlight.server.model.EmailClient
import streetlight.server.model.SendEmailResult
import kotlin.time.Clock
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger("LogEmailClient")

/** Writes each email to the log in place of sending it, as a development build does, and answers as a send would. */
class LogEmailClient : EmailClient {
    override suspend fun sendEmail(email: Email): SendEmailResult {
        log.info { "email to ${email.to}: ${email.subject}\n${email.textBody}" }
        return SendEmailResult(email.to, Clock.System.now().toString(), "log-${Uuid.random()}", errorCode = 0, message = "OK")
    }
}
