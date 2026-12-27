package streetlight.server.docs

import kampfire.api.toMarkdown
import koala.model.DocSection

/** The sections of `SiteDoc.PageIntro`. Its screenshots are taken by `tools/docShots`. */
internal val PageIntroSections get() = listOf(
    DocSection(null, PageIntroIntro),
    DocSection("Card", CardIntroContent),
    DocSection("Hero", HeroIntroContent),
    DocSection("Cutout", CutoutIntroContent),
)

// language="MD"
private val PageIntroIntro get() = """

The page intro sets the stage for content. It is often the first thing a user will see. It should help the user recognize that they've found the right page and give the content the introduction it wants, however simple or elaborate.

""".toMarkdown()

// language="MD"
private val CardIntroContent get() = """

![The feed of galaxies](/www/img/docs/intro-card.webp)

An image beside the title, with a short line under it. Use it when the image is not wide enough to fill the page, or when the title and the image matter equally. On a narrow screen, the title goes below the image.

```kotlin
pageHeader(
    title = "Galaxies",
    descriptor = "Streetlight Communities",
    image = SiteImage.HelixNebula,
)
```

""".toMarkdown()

// language="MD"
private val HeroIntroContent get() = """

![The page of a location](/www/img/docs/intro-hero.webp)

An image across the full width of the page, dissolving into the title. Use it when there is a wide image worth featuring.

```kotlin
heroHeader(
    title = location.label,
    descriptor = "at",
    image = location.image,
    subtitle = location.sublabel,
)
```

""".toMarkdown()

// language="MD"
private val CutoutIntroContent get() = """

![A song in the Music Studio](/www/img/docs/intro-cutout.webp)

A small title over a woven pattern, with the content set into it below. Use it when there is no image for the page, or when the content should start near the top. It has room for a back arrow and one action.

```kotlin
topSection(
    label = music.name,
    onBack = { portal.go(MusicStudioIndexRoute) },
    icon = settingsAction,
) {
    musicTabs()
}
```

""".toMarkdown()
