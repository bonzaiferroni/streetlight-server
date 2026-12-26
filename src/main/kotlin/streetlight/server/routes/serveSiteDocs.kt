package streetlight.server.routes

import streetlight.server.service.readDocContent
import kampfire.model.toOutcome
import klutch.server.getApi
import streetlight.model.Api
import streetlight.server.docs.SiteDocSource
import streetlight.server.model.ApiScope
import streetlight.web.model.SiteDocTable
import streetlight.web.model.SiteDocTree

fun ApiScope.serveSiteDocs() {
    // a doc without a source stops the server here, at startup
    SiteDocTree.nodes.keys.forEach { SiteDocSource.sections.getValue(it) }

    getApi(Api.Docs) {
        val docId = it.data
        readDocContent(docId).toOutcome()
    }

    getApi(Api.DocsTable) {
        SiteDocTable.toOutcome()
    }
}