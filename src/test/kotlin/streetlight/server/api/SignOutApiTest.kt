package streetlight.server.api

import kampfire.api.UserApi
import kampfire.api.Username
import kampfire.model.AccountType
import kampfire.model.PasswordVerification
import kampfire.model.SignUpRequest
import klutch.server.generateToken
import streetlight.model.Api
import streetlight.server.toDataOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals

class SignOutApiTest : ApiTest() {

    @Test
    fun `a sign-out after the account is deleted succeeds`() = runApiTest {
        val request = SignUpRequest(Username("casey"), null, null, AccountType.Guest, stayLoggedIn = true)
        val guestId = server.authorizer.createGuestUser(request, generateToken()).toDataOrThrow()
        signIn(server.authorizer.authorizeNewAccount(guestId, stayLoggedIn = true))
        postApi(Api.AccountAction.DeleteAccount, PasswordVerification(null)).toDataOrThrow()

        assertEquals(true, postApi(UserApi.Logout).toDataOrThrow(), "signing out with the session already gone should succeed")
    }

    @Test
    fun `a signed-out user can sign out`() = runApiTest {
        assertEquals(true, postApi(UserApi.Logout).toDataOrThrow(), "signing out with no session should succeed")
    }
}
