package streetlight.server.docs

import kampfire.api.toMarkdown
import koala.model.DocSection

/** The sections of `SiteDoc.Listing`. Its screenshots are taken by `tools/docShots`. */
internal val ListingSections get() = listOf(
    DocSection(null, ListingIntro),
    DocSection("Cells", CellsContent),
    DocSection("Action Row", ActionRowContent),
    DocSection("Feed Row", FeedRowContent),
    DocSection("Heading", ListingHeadingContent),
    DocSection("Search and Filter", ListingSearchContent),
    DocSection("More", ListingMoreContent),
    DocSection("Empty List", EmptyListContent),
)

// language="MD"
private val ListingIntro get() = """

A listing presents a collection, so the reader can scan it, compare its items and choose one. Most listings are built from the same few features. Use the ones the collection needs. A short list may want only a heading and its rows.

""".toMarkdown()

// language="MD"
private val CellsContent get() = """

![An event, with its cells at the end](/www/img/docs/listing-cells.webp)

Small facts in a row, each an icon or a label with a value. Cells wrap to fit the width, and the last one fills its row. A cell can link to what it names.

Use cells for facts that are a few words long and that the items have in common, such as a time, a place or a person. Keep them in the same order in every item, so the reader can find one fact down the whole list. Leave out a cell when its fact is unknown. Anything that takes a sentence belongs in the text.

```kotlin
cellGrid {
    cell(SvgFile.Calendar.small, startsAt.toFutureFormat())
    cell(SvgFile.Clock.small, startsAt.toTimeFormat())
    cell(SvgFile.MapPin.small, locationName, locationRoute)
}
```

""".toMarkdown()

// language="MD"
private val ActionRowContent get() = """

![The notations of a track in the Music Studio](/www/img/docs/listing-action-row.webp)

One line for each item: its name, with its actions at the end. It can also have a small image and a short line under the name.

Use it for things the reader owns or manages, where they already know the items and came to do something with them.

```kotlin
actionRow(
    label = track.nameOf(notationId),
    onClick = { setFocus(NotationFocus(trackId, notationId)) },
    icons = listOf(
        IconAction(SvgFile.Trash.small, "Remove") {
            model.removeNotation(notationId)
        },
    ),
)
```

""".toMarkdown()

// language="MD"
private val FeedRowContent get() = """

An image, a title, a summary and cells. Use it for things the reader is discovering, such as events, posts and locations.

It takes an `Entity`, which is anything with roughly those properties. The cells come from the entity, so a kind of item shows the same facts in every feed.

```kotlin
feedRow(entity)
```

#### View Modes

The reader chooses how feeds look, and the choice applies to every feed on the site. A feed row has to work in all three modes.

**Minimal** shows the title and the main facts, to scan many items at once.

![A feed in the Minimal mode](/www/img/docs/listing-feed-minimal.webp)

**Row** adds the summary and the cells.

![A feed in the Row mode](/www/img/docs/listing-feed-row.webp)

**Grid** gives each item a card with a large image. It is the mode a new visitor sees.

![A feed in the Grid mode](/www/img/docs/listing-feed-grid.webp)

""".toMarkdown()

// language="MD"
private val ListingHeadingContent get() = """

![The heading of a city's feeds](/www/img/docs/listing-heading.webp)

A heading introduces the listed content. It may also share a row with controls related to the content.

A `feedSection` is ideal for introducing entity listings expressed as feed rows.

```kotlin
feedSection(content.feed) { CityRoute(city.slug, it) }
```

An `actionSection` heads a list of action rows. The button that adds an item goes at the end.

```kotlin
actionSection(
    label = "Songs",
    icons = listOf(IconAction(SvgFile.Plus.small, "New") { model.addSong() }),
) {
    songs.forEach { actionRow(it.name) }
}
```

""".toMarkdown()

// language="MD"
private val ListingSearchContent get() = """

![The filter and search of an events feed](/www/img/docs/listing-search.webp)

These go between the heading and the list, with the filter at the start and the search at the end.

Use search when a list can outgrow what a reader will scroll through and they may know the name of what they want. Use a filter when the items fall into kinds that a reader would choose between, such as types of event. A short list needs neither.

A `feedSection` adds the search to each type of feed that `FeedType.isSearched` names, and the filter to events.

""".toMarkdown()

// language="MD"
private val ListingMoreContent get() = """

A long list loads a page at a time. A "more" button at the end loads the next page, and goes away when there is nothing left to load.

The reader decides when to continue, so they can reach the foot of the page. A `feedSection` adds the button while its feed has a `nextCursor`.

""".toMarkdown()

// language="MD"
private val EmptyListContent get() = """

![A feed with nothing in it](/www/img/docs/listing-empty.webp)

When a list has no items, show a short message where they would be. The heading and controls stay, so the reader knows what belongs there.

A feed shows an icon over a short message, as in the picture.

```kotlin
emptyFeed()
```

Any other list uses one line that names what is missing. When the reader can add the first item, invite them to.

```kotlin
centeredText("No comments here yet, be the first.")
```

""".toMarkdown()
