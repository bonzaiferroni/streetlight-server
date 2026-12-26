package streetlight.server.docs

import kampfire.api.toMarkdown
import koala.model.DocSection

/** The sections of `SiteDoc.Guidelines`. */
internal val GuidelinesSections get() = listOf(DocSection(null, GuidelinesIntro))

// language="MD"
private val GuidelinesIntro get() = """

How we design the interface of Streetlight, and how to build one with koala. The guidelines are still to be written.

""".toMarkdown()
