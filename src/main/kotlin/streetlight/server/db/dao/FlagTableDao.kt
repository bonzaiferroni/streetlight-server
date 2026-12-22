package streetlight.server.db.dao

import klutch.db.DbService
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.data.Flag
import streetlight.model.data.FlagId
import streetlight.model.data.NewFlag
import streetlight.model.data.StarId
import streetlight.server.db.tables.FlagTable
import streetlight.server.db.tables.createFlag
import kotlin.time.Instant

class FlagTableDao: DbService() {

    /** Keeps the report [newFlag] by [flaggerId], in place of their earlier report of the same record. */
    suspend fun upsertFlag(flaggerId: StarId, newFlag: NewFlag, now: Instant) = dbQuery {
        val updated = FlagTable.update({ FlagTable.flaggerId.eq(flaggerId.value) and FlagTable.recordId.eq(newFlag.recordId) }) {
            it[policyId] = newFlag.policyId?.value
            it[note] = newFlag.note
            it[updatedAt] = now
        }
        if (updated == 0) {
            FlagTable.insert {
                it.createFlag(Flag(FlagId.random(), flaggerId, newFlag.policyId, newFlag.recordId, newFlag.recordType, newFlag.note, now, now))
            }
        }
    }
}
