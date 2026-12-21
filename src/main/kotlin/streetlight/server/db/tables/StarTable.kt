package streetlight.server.db.tables

import streetlight.model.data.ImageTarget
import kampfire.api.PasswordHash
import kampfire.api.Username
import kampfire.api.toEmailAddress
import kampfire.api.toUsername
import kampfire.model.AccountType
import kampfire.model.HashedToken
import kampfire.model.UserRecord
import kampfire.model.UserRole
import klutch.db.image
import klutch.db.jsonbConfig
import org.jetbrains.exposed.v1.core.LikePattern
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.notLike
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.datetime.CurrentDateTime
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb
import streetlight.model.data.EmailStatus
import streetlight.model.data.IdentityVisibility
import streetlight.model.data.PageDesign
import streetlight.model.data.StarEdit
import streetlight.model.data.StarId
import kotlin.time.Clock

object StarTable: UuidTable("star"), ImageColumnTable {
    // td: support hometown
    val cityId = reference("city_id", CityTable.id, onDelete = ReferenceOption.SET_NULL).nullable().index()
    val username = text("username").uniqueIndex()
    val passwordHash = text("hashed_password").nullable() // td: rename to password_hash
    val disabledPasswordHash = text("disabled_password_hash").nullable()
    val email = text("email").nullable().uniqueIndex()
    val roles = array<Int>("roles")
    val name = text("name").nullable()
    val tagline = text("tagline").nullable()
    val description = text("description").nullable()
    val identityVisibility = enumeration<IdentityVisibility>("identity_visibility").default(IdentityVisibility.Private)
    val accountType = enumeration<AccountType>("account_type")
    val humanId = reference("human_id", StarTable, onDelete = ReferenceOption.CASCADE).nullable().uniqueIndex()
    val emailStatus = enumeration<EmailStatus>("email_status").nullable()
    val sweepPostsOnDelete = bool("sweep_posts_on_delete").default(true)
    val scoutLevel = integer("scout_level").default(0)
    val skillCount = integer("skill_count").default(0)
    val stripeId = text("stripe_id").nullable()
    val venmoId = text("venmo_id").nullable()
    val paypalId = text("paypal_id").nullable()
    val cashAppId = text("cashapp_id").nullable()
    override val image = image("image").nullable()
    override val imageTarget = ImageTarget.Star
    val design = jsonb<PageDesign>("design", jsonbConfig).nullable()
    val guestToken = char("guest_token", 64).uniqueIndex().nullable()
    val activeAt = timestamp("active_at").defaultExpression(CurrentTimestamp)
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")

    init {
        uniqueIndex("star_username_lower_unique", functions = listOf(username.lowerCase()))
        check("agent_has_human") {
            (accountType.eq(AccountType.Agent) and humanId.isNotNull()) or
                (accountType.neq(AccountType.Agent) and humanId.isNull())
        }
        checkNameEnding("agent_has_name", AccountType.Agent, Username.AGENT_ENDING)
        checkNameEnding("daemon_has_name", AccountType.Daemon, Username.DAEMON_ENDING)
    }

    /** Checks that a name has [ending] exactly when its account is of [type]. */
    private fun checkNameEnding(constraintName: String, type: AccountType, ending: String) = check(constraintName) {
        val pattern = LikePattern("%${ending.replace("_", "\\_")}")
        (accountType.eq(type) and username.lowerCase().like(pattern)) or
            (accountType.neq(type) and username.lowerCase().notLike(pattern))
    }
}

fun List<Int>.toRoleSet() = map { ordinal -> UserRole.entries[ordinal] }.toSet()

fun ResultRow.toUserRecord() = UserRecord(
    userId = StarId(this[StarTable.id].value),
    username = this[StarTable.username].toUsername(),
    passwordHash = this[StarTable.passwordHash]?.let { PasswordHash(it) } ,
    disabledPasswordHash = this[StarTable.disabledPasswordHash]?.let { PasswordHash(it) },
    email = this[StarTable.email]?.toEmailAddress(),
    roles = this[StarTable.roles].toRoleSet(),
    accountType = this[StarTable.accountType],
    guestToken = this[StarTable.guestToken]?.let { HashedToken(it) },
    activeAt = this[StarTable.activeAt],
    createdAt = this[StarTable.createdAt],
    updatedAt = this[StarTable.updatedAt],
    humanId = this[StarTable.humanId]?.let { StarId(it.value) },
)

fun UpdateBuilder<*>.createUser(user: UserRecord) {
    this[StarTable.id] = user.userId.value
    this[StarTable.accountType] = user.accountType
    this[StarTable.humanId] = user.humanId?.value
    this[StarTable.createdAt] = user.createdAt
    updateUser(user)
}

fun UpdateBuilder<*>.updateUser(user: UserRecord) {
    this[StarTable.username] = user.username.value
    this[StarTable.passwordHash] = user.passwordHash?.value
    this[StarTable.roles] = user.roles.map { role -> role.ordinal }.toList()
    this[StarTable.guestToken] = user.guestToken?.value
    this[StarTable.updatedAt] = user.updatedAt
}

fun UpdateBuilder<*>.updateStar(edit: StarEdit) {
    this[StarTable.description] = edit.description?.value
    this[StarTable.tagline] = edit.tagline
    this[StarTable.image] = edit.image
    this[StarTable.design] = edit.design
}
