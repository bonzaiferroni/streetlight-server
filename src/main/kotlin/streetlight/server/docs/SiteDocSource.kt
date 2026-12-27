package streetlight.server.docs

import koala.model.DocId
import koala.model.DocSection
import streetlight.web.model.SiteDoc

/**
 * The text of each doc of [SiteDoc], by id.
 *
 * It is kept on the server so the browser's bundle holds only the docs' ids and titles. Every doc in the tree needs
 * a source here.
 */
object SiteDocSource {
    val sections: Map<DocId, List<DocSection>> = mapOf(
        SiteDoc.About.docId to AboutSections,
        SiteDoc.Team.docId to TeamSections,
        SiteDoc.Ideas.docId to IdeasSections,
        SiteDoc.Roadmap.docId to RoadmapSections,
        SiteDoc.Privacy.docId to PrivacySections,
        SiteDoc.Guidelines.docId to GuidelinesSections,
        SiteDoc.PageIntro.docId to PageIntroSections,
        SiteDoc.Listing.docId to ListingSections,
    )
}
