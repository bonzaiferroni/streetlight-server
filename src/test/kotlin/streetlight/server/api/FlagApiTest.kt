package streetlight.server.api

import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kampfire.api.EmailAddress
import kampfire.api.Username
import streetlight.model.Api
import streetlight.model.data.NewFlag
import streetlight.model.data.RecordType
import streetlight.server.TestDefault
import streetlight.server.db.tables.FlagTable
import streetlight.server.registerAdmin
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

    @Test
    fun `an admin reads an open report and closes it`() = runApiTest {
        server.registerStar(TestDefault.username, TestDefault.emailAddress, TestDefault.password)
        signInAs(TestDefault.username.value)
        postApi(Api.Flags.Create, NewFlag(recordId, RecordType.Post, null, "spam")).toDataOrThrow()

        server.registerAdmin(Username("root"), EmailAddress("root@gmail.com"))
        signInAs("root")
        val report = getApi(Api.Flags.ReadOpen).toDataOrThrow().single()
        assertEquals(TestDefault.username, report.reporter)
        assertEquals("spam", report.flag.note)

        postApi(Api.Flags.Resolve, report.flag.flagId).toDataOrThrow()
        assertEquals(emptyList(), getApi(Api.Flags.ReadOpen).toDataOrThrow())
    }

    @Test
    fun `only an admin reads reports`() = runApiTest {
        server.registerStar(TestDefault.username, TestDefault.emailAddress, TestDefault.password)
        signInAs(TestDefault.username.value)

        getApi(Api.Flags.ReadOpen).toProblemOrThrow()
    }

    private fun notes() = transaction {
        FlagTable.selectAll().map { it[FlagTable.note] }
    }
}
