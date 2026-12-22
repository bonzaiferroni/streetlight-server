package streetlight.server.api

import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import streetlight.model.Api
import streetlight.model.data.NewFlag
import streetlight.model.data.RecordType
import streetlight.server.TestDefault
import streetlight.server.db.tables.FlagTable
import streetlight.server.registerStar
import streetlight.server.toDataOrThrow
import streetlight.server.toProblemOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class FlagApiTest : ApiTest() {

    private val recordId = Uuid.random()

    @Test
    fun `a report is kept, and a second by the same streetlighter updates it`() = runApiTest {
        server.registerStar(TestDefault.username, TestDefault.emailAddress, TestDefault.password)
        signInAs(TestDefault.username.value)

        postApi(Api.Flags.Create, NewFlag(recordId, RecordType.Post, null, "spam")).toDataOrThrow()
        postApi(Api.Flags.Create, NewFlag(recordId, RecordType.Post, null, "worse than spam")).toDataOrThrow()

        assertEquals(listOf("worse than spam"), notes())
    }

    @Test
    fun `a signed-out visitor cannot report`() = runApiTest {
        postApi(Api.Flags.Create, NewFlag(recordId, RecordType.Post, null, null)).toProblemOrThrow()

        assertEquals(emptyList(), notes())
    }

    @Test
    fun `a note longer than the limit is refused`() = runApiTest {
        server.registerStar(TestDefault.username, TestDefault.emailAddress, TestDefault.password)
        signInAs(TestDefault.username.value)

        postApi(Api.Flags.Create, NewFlag(recordId, RecordType.Post, null, "a".repeat(2001))).toProblemOrThrow()

        assertEquals(emptyList(), notes())
    }

    private fun notes() = transaction {
        FlagTable.selectAll().map { it[FlagTable.note] }
    }
}
