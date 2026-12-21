package streetlight.server.api

import kampfire.api.Password
import kampfire.api.Username
import kampfire.api.obfuscatePassword
import kampfire.model.AccountType
import kampfire.model.PasswordVerification
import kampfire.model.SignUpRequest
import klutch.server.generateToken
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import streetlight.model.Api
import streetlight.server.TestDefault
import streetlight.server.db.tables.StarTable
import streetlight.server.registerStar
import streetlight.server.toDataOrThrow
import streetlight.server.toProblemOrThrow
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountDeletionApiTest : ApiTest() {

    @Test
    fun `a guest deletes their account without a password and is signed out`() = runApiTest {
        val request = SignUpRequest(Username("casey"), null, null, AccountType.Guest, stayLoggedIn = true)
        val guestId = server.authorizer.createGuestUser(request, generateToken()).toDataOrThrow()
        signIn(server.authorizer.authorizeNewAccount(guestId, stayLoggedIn = true))
        assertTrue(isStored("casey"))

        postApi(Api.AccountAction.DeleteAccount, PasswordVerification(null)).toDataOrThrow()

        assertFalse(isStored("casey"), "the guest should be gone")
        getApi(Api.Stars.ReadAccount).toProblemOrThrow()
    }

    @Test
    fun `a registered user deletes their account only with their password`() = runApiTest {
        val username = TestDefault.username.value
        server.registerStar(TestDefault.username, TestDefault.emailAddress, TestDefault.password)
        signInAs(username)

        listOf(null, "not my password".toPasswordNow()).forEach { passwordNow ->
            postApi(Api.AccountAction.DeleteAccount, PasswordVerification(passwordNow)).toProblemOrThrow()
            assertTrue(isStored(username), "the account should stay without the right password")
        }

        val passwordNow = TestDefault.password.obfuscatePassword()
        postApi(Api.AccountAction.DeleteAccount, PasswordVerification(passwordNow)).toDataOrThrow()

        assertFalse(isStored(username), "the account should be gone")
    }

    private fun String.toPasswordNow() = Password(this).obfuscatePassword()

    private fun isStored(username: String) = transaction {
        StarTable.selectAll().where { StarTable.username.eq(username) }.any()
    }
}
