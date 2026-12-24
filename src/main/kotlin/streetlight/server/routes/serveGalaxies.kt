package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import streetlight.server.plugins.RateLimits
import streetlight.server.service.OmniService
import streetlight.server.service.checkImageAndStore
import streetlight.server.service.readGalaxyContent
import io.ktor.server.routing.RoutingContext
import kampfire.api.Slug
import kampfire.api.toSlug
import kampfire.api.isValid
import kampfire.model.AccountType
import kampfire.model.CoreProblem
import kampfire.model.HttpProblem
import kampfire.model.Ok
import kampfire.model.Problem
import kampfire.model.Outcome
import kampfire.model.toOutcome
import kampfire.model.toDataOr
import kampfire.model.toOk
import klutch.db.model.Identity
import klutch.server.getApi
import klutch.server.postApi
import streetlight.model.Api
import streetlight.model.data.toRecordId
import streetlight.server.db.tables.GalaxyTable
import streetlight.server.model.*
import klutch.server.authGate
import klutch.server.provide
import klutch.server.readParamOrNull
import streetlight.model.data.City
import streetlight.model.data.GalaxyConfig
import streetlight.model.data.GalaxyEdit
import streetlight.model.data.MarkId
import streetlight.model.data.PostPermission
import streetlight.model.data.EntityCursor

fun ApiScope.serveGalaxies() {
    val omni = provide<OmniService>()

    authGate(optional = true) {
        getApi(Api.Galaxies.Top) {
            val identity = call.getIdentityOrNull()
            Ok(dao.galaxy.readTopGalaxies(identity?.callerId))
        }

        getApi(Api.Galaxies.ReadGalaxySlug, { it.toSlug() }) {
            val id = it.data
            val identity = call.getIdentityOrNull()
            dao.galaxy.readGalaxy(id, identity?.callerId).toOutcome()
        }

        postApi(Api.Galaxies.ReadGalaxies) {
            val galaxyIds = it.data
            val identity = call.getIdentityOrNull()
            Ok(dao.galaxy.readGalaxies(galaxyIds, identity?.callerId))
        }

        postApi(Api.Galaxies.ReadMultiPosts) {
            val galaxyIds = it.data
            val identity = call.getIdentityOrNull()
            Ok(dao.post.readGalaxyPosts(galaxyIds, identity?.callerId))
        }

        getApi(Api.Galaxies.ReadPostId, { it.toRecordId() }) {
            val postId = it.data
            val identity = call.getIdentityOrNull()
            // td: add marks
            dao.post.readPost(postId, identity?.callerId).toOutcome()
        }

        getApi(Api.Galaxies.ReadContent, { it.toSlug() }) {
            val identity = call.getIdentityOrNull()
            Ok(readGalaxyContent(it.data, identity?.callerId) ?: return@getApi HttpProblem.NotFound)
        }

        getApi(Api.Galaxies.ReadUserGalaxies) {
            when(val callerId = call.getIdentityOrNull()?.callerId) {
                null -> dao.galaxy.readTopGalaxies(null)
                else -> dao.galaxy.readUserGalaxies(callerId)
            }.toOutcome()
        }
    }

    authGate {
        suspend fun handleEdit(
            edit: GalaxyEdit,
            identity: Identity,
            block: suspend (City?, GalaxyEdit) -> Outcome<Slug>
        ): Outcome<Slug> {
            val starId = identity.callerId
            val city = edit.cityId?.let { dao.city.readCity(it) }
            val imageUserId = starId.takeIf { edit.image?.isRelative ?: false }
            val image = checkImageAndStore(imageUserId, edit.galaxyId, edit.image, GalaxyTable)
                .toDataOr { return it }

            return block(city, edit.copy(image = image))
        }

        rateLimit(RateLimits.Uploads) {
            postApi(Api.Galaxies.CreateGalaxy) {
                val edit = it.data
                val identity = call.getIdentity()
                if (identity.accountType == AccountType.Guest) {
                    return@postApi Problem("Only a registered streetlighter can found a galaxy.")
                }
                val slug = edit.slug?.takeIf { slug -> slug.isValid() } ?: return@postApi CoreProblem.InvalidSlug
                galaxyEditProblemOrNull(edit)?.let { problem -> return@postApi problem }
                if (!dao.galaxy.isSlugAvailable(slug)) return@postApi HttpProblem.Conflict
                handleEdit(edit, identity) { city, edit ->
                    dao.galaxy.create(edit, identity.callerId, city).also { slug ->
                        val name = requireNotNull(edit.name) { "name not found" }
                        omni.sendGalaxyFounded(name, slug, identity.username)
                    }.toOk()
                }
            }
        }

        rateLimit(RateLimits.Uploads) {
            postApi(Api.Galaxies.UpdateGalaxy) {
                val edit = it.data
                val identity = call.getIdentity()
                val galaxyId = edit.galaxyId ?: return@postApi HttpProblem.BadRequest
                if (!identity.isAdmin && !dao.galaxy.isHost(galaxyId, identity.callerId)) {
                    return@postApi HttpProblem.NotAuthorized
                }
                galaxyEditProblemOrNull(edit)?.let { problem -> return@postApi problem }
                handleEdit(edit, identity) { city, edit ->
                    dao.galaxy.update(edit, city).toOk()
                }
            }
        }

        postApi(Api.Galaxies.UpdatePost) {
            val edit = it.data
            val identity = call.getIdentity()
            val postId = edit.postId ?: error("postId not found")

            dao.post.update(postId, edit, identity.callerId).toOutcome()
        }

        getApi(Api.Galaxies.ReadConfig, { it.toSlug() }) {
            val slug = it.data
            val identity = call.getIdentity()
            // gate here by identity or admin?
            val galaxy = dao.galaxy.readGalaxy(slug, identity.callerId) ?: return@getApi HttpProblem.NotFound
            val marks = dao.galaxy.readFeedMarks(galaxy.galaxyId)
            Ok(GalaxyConfig(galaxy, marks))
        }

        getApi(Api.Galaxies.ReadLights) {
            val callerId = call.getIdentity().callerId
            Ok(dao.light.readGalaxyLights(callerId))
        }

        postApi(Api.Galaxies.RemovePost) {
            val postId = it.data
            val identity = call.getIdentity()
            Ok(dao.post.removePost(postId, identity))
        }

        rateLimit(RateLimits.Posting) {
            postApi(Api.Galaxies.CreatePost) {
                val identity = call.getIdentity()
                val galaxy = dao.galaxy.readGalaxy(it.data.galaxyId, identity.callerId) ?: return@postApi HttpProblem.NotFound
                val isOpen = when (galaxy.postPermission) {
                    PostPermission.Guest -> true
                    PostPermission.Registered -> identity.accountType == AccountType.Registered
                    PostPermission.Host -> false
                }
                if (!isOpen && !identity.isAdmin && !dao.galaxy.isHost(galaxy.galaxyId, identity.callerId)) {
                    return@postApi HttpProblem.NotAuthorized
                }
                dao.post.create(it.data, identity.callerId).toOutcome()
            }
        }

        postApi(Api.Galaxies.UpdateMark) {
            dao.post.updateMark(it.data, call.getIdentity().callerId)
            Ok(Unit)
        }
    }
}

private fun galaxyEditProblemOrNull(edit: GalaxyEdit): Problem? = when {
    !GalaxyEdit.isValidName(edit.name?.trim()) || edit.geoRect == null -> HttpProblem.BadRequest
    else -> null
}

