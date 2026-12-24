package streetlight.server.service

import kampfire.api.Username
import kampfire.api.UsernameCase
import kampfire.api.isValid
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UsernameRollerTest {

    @Test
    fun `a rolled name holds at most 16 letters in every case`() {
        UsernameCase.entries.forEach { case ->
            rolls(case).forEach { name ->
                assertTrue(name.count { it.isLetter() } <= 16, "$name should hold at most 16 letters")
            }
        }
    }

    @Test
    fun `a rolled name is a valid username in every case`() {
        UsernameCase.entries.forEach { case ->
            rolls(case).forEach { name -> assertTrue(Username(name).isValid, "$name should be a valid username") }
        }
    }

    @Test
    fun `snake and kebab names are lowercase words joined by their separator`() {
        val separators = mapOf(UsernameCase.Snake to '_', UsernameCase.Kebab to '-')
        separators.forEach { (case, separator) ->
            rolls(case).forEach { name ->
                assertEquals(name.lowercase(), name, "$name should be lowercase")
                assertTrue(name.split(separator).all { word -> word.isNotEmpty() && word.all { it.isLetter() } }, "$name should be words joined by $separator")
            }
        }
    }

    @Test
    fun `a PascalCase name is capitalized words with no separator`() {
        rolls(UsernameCase.Pascal).forEach { name ->
            assertTrue(name.first().isUpperCase() && name.all { it.isLetter() }, "$name should be capitalized letters only")
        }
    }

    @Test
    fun `the same seed rolls the same name`() {
        val first = UsernameRoller.rollUsername(UsernameCase.Pascal, Random(7))
        val second = UsernameRoller.rollUsername(UsernameCase.Pascal, Random(7))

        assertEquals(first, second, "a roll should depend only on its random source")
    }

    private fun rolls(case: UsernameCase) = List(2000) { UsernameRoller.rollUsername(case, Random(it)).value }
}
