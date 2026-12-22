package streetlight.server.db.dao

import kampfire.api.Username
import klutch.db.DbService
import klutch.utils.eq
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.data.*
import streetlight.server.db.tables.*
import kotlin.time.Instant

class FlagTableDao: DbService() {

    /** Keeps the report [newFlag] by [flaggerId], in place of their earlier report of the same record. */
    suspend fun upsertFlag(flaggerId: StarId, newFlag: NewFlag, now: Instant) = dbQuery {
        val updated = FlagTable.update({ FlagTable.flaggerId.eq(flaggerId.value) and FlagTable.recordId.eq(newFlag.recordId) }) {
            it[policyId] = newFlag.policyId?.value
            it[note] = newFlag.note
            it[resolvedAt] = null
            it[updatedAt] = now
        }
        if (updated == 0) {
            FlagTable.insert {
                it.createFlag(Flag(FlagId.random(), flaggerId, newFlag.policyId, newFlag.recordId, newFlag.recordType, newFlag.note, null, now, now))
            }
        }
    }

    /** The reports not yet resolved, newest first. */
    suspend fun readOpen(): List<FlagReport> = dbQuery {
        val rows = FlagTable
            .join(StarTable, JoinType.LEFT, FlagTable.flaggerId, StarTable.id)
            .join(PolicyTable, JoinType.LEFT, FlagTable.policyId, PolicyTable.id)
            .select(FlagTable.columns + StarTable.username + PolicyTable.label)
            .where { FlagTable.resolvedAt.isNull() }
            .orderBy(FlagTable.updatedAt, SortOrder.DESC)
            .toList()
        val postIds = rows.filter { it[FlagTable.recordType] == RecordType.Post }.map { it[FlagTable.recordId] }
        val postPaths = PostTable.join(GalaxyTable, JoinType.INNER, PostTable.galaxyId, GalaxyTable.id)
            .select(PostTable.id, GalaxyTable.slug)
            .where { PostTable.id.inList(postIds) }
            .associate { it[PostTable.id].value to "/g/${it[GalaxyTable.slug]}" }
        rows.map {
            FlagReport(
                flag = it.toFlag(),
                reporter = it.getOrNull(StarTable.username)?.let(::Username),
                policyLabel = it.getOrNull(PolicyTable.label),
                recordPath = postPaths[it[FlagTable.recordId]],
            )
        }
    }

    /** Marks the report [flagId] resolved; false when there is no such report. */
    suspend fun resolve(flagId: FlagId, now: Instant) = dbQuery {
        FlagTable.update({ FlagTable.id.eq(flagId.value) }) {
            it[resolvedAt] = now
        } > 0
    }
}
