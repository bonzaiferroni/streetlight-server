package streetlight.server.api

import kampfire.api.UserApi
import kampfire.api.UsernameCase
import streetlight.server.toDataOrThrow
import kotlin.test.Test
import kotlin.test.assertTrue

class UsernameRollApiTest : ApiTest() {

    @Test
    fun `a signed-out user rolls a username in the case they ask for`() = runApiTest {
        val kebab = getApi(UserApi.RollUsername, UsernameCase.Kebab).toDataOrThrow().value
        val snake = getApi(UserApi.RollUsername, UsernameCase.Snake).toDataOrThrow().value

        assertTrue('-' in kebab && kebab == kebab.lowercase(), "$kebab should be kebab-case")
        assertTrue('_' in snake && snake == snake.lowercase(), "$snake should be snake_case")
    }
}
