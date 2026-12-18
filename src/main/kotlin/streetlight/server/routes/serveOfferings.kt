package streetlight.server.routes

import io.ktor.server.plugins.ratelimit.rateLimit
import streetlight.server.plugins.RateLimits
import klutch.server.authGate
import klutch.server.getApi
import klutch.server.postApi
import kampfire.model.Ok
import streetlight.model.Api
import streetlight.model.data.toRecordId
import streetlight.server.model.ApiScope
import streetlight.server.model.getIdentity
import streetlight.server.model.getIdentityOrNull
import streetlight.server.service.createOffering
import streetlight.server.service.readOffering
import streetlight.server.service.readStarOfferings
import streetlight.server.service.updateOffering
import streetlight.server.utils.starId

fun ApiScope.serveOfferings() {
    authGate(optional = true) {
        getApi(Api.Offerings.Read, { it.toRecordId() }) {
            readOffering(it.data, call.getIdentityOrNull()?.callerId)
        }
        getApi(Api.Offerings.ReadSkillIds, { it.toRecordId() }) {
            Ok(dao.offering.readSkillIds(it.data))
        }
    }

    authGate {
        getApi(Api.Offerings.ReadMine) {
            readStarOfferings(call.getIdentity().starId)
        }

        rateLimit(RateLimits.Uploads) {
            postApi(Api.Offerings.Create) {
                createOffering(call.getIdentity().callerId, it.data)
            }
        }

        rateLimit(RateLimits.Uploads) {
            postApi(Api.Offerings.Update) {
                updateOffering(call.getIdentity().callerId, it.data)
            }
        }
    }
}
