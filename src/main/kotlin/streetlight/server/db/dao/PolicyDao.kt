package streetlight.server.db.dao

import klutch.db.DbService
import klutch.db.read
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import streetlight.model.data.Policy
import streetlight.model.data.PolicyScope
import streetlight.server.db.tables.PolicyTable
import streetlight.server.db.tables.toPolicy
import streetlight.server.db.tables.createPolicy

class PolicyDao: DbService() {
    suspend fun create(policy: Policy) = dbQuery {
        PolicyTable.insert {
            it.createPolicy(policy)
        }
    }

    /** The policies anyone may report a record against, in the order they were written. */
    suspend fun readReportable() = dbQuery {
        PolicyTable.read { it.isReportable.eq(true) and it.policyScope.eq(PolicyScope.Universe) }
            .orderBy(PolicyTable.createdAt)
            .map { it.toPolicy() }
    }

    suspend fun readLabel(label: String) = dbQuery {
        PolicyTable.read { it.label.eq(label) }.firstOrNull()?.toPolicy()
    }
}