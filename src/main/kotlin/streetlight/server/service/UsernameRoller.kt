package streetlight.server.service

import kampfire.api.Username
import kampfire.api.UsernameCase
import kampfire.api.toUsername
import klutch.db.services.SessionService
import kotlin.random.Random

private const val MAX_ROLL_LENGTH = 16
private const val ROLL_TRIES = 5

/** The word lists and templates that "Choose for me" rolls a username from. */
object UsernameRoller {
    // adjectives
    private val moods = words(
        """
        Sly Shy Bold Brave Merry Jolly Lucky Sleepy Plucky Dapper Grumpy Snappy Hungry Curious Witty Sunny
        Cheery Gentle Fierce Sneaky Rowdy Zany Giddy Peppy Moody Breezy Chill Cozy Feisty Quirky Wily Nimble
        Noble Proud Humble Quiet Loud Odd Wild Calm Keen Cool Swift Lazy Busy Fancy Funky Jazzy Groovy Spry
        Snazzy Spiffy Nifty Dandy Dizzy Fuzzy Fluffy Scrappy Swanky Sassy Bouncy Jumpy Perky Wiggly Spooky
        Mellow
        """
    )
    private val glow = words(
        """
        Neon Dim Bright Starry Moonlit Dusky Golden Silver Shiny Glossy Misty Foggy Rainy Stormy Frosty Amber
        Cosmic Lunar Solar Velvet Twilit Hazy Glowy Sparky
        """
    )
    private val tastes = words(
        """
        Spicy Salty Sweet Saucy Toasty Fizzy Sticky Zesty Crispy Cheesy Crunchy Buttery Sugary Smoky Tangy Minty
        Peachy Juicy Greasy Sour
        """
    )
    private val sizes = words(
        """
        Wee Tiny Little Big Grand Mighty Giant Mini Jumbo Teeny
        """
    )
    private val colors = words(
        """
        Red Blue Green Pink Teal Rusty Coral Indigo Violet Scarlet
        """
    )

    // nouns
    private val critters = words(
        """
        Cat Crow Fox Rat Owl Moth Bat Toad Gull Mutt Hound Pigeon Possum Sparrow Cricket Beetle Raccoon Mouse
        Dog Pup Kitten Ferret Badger Otter Skunk Squirrel Hare Frog Snail Wasp Bee Ant Lizard Gecko Newt Magpie
        Raven Robin Wren Finch Duck Goose Swan Heron Bear Wolf Coyote Weasel Mole Eel Crab Pug Hen Cub Yak Emu
        Elk Koi Gnat Slug Lark Boa
        """
    )
    private val eats = words(
        """
        Taco Bao Gyro Bagel Churro Donut Crepe Kebab Nacho Waffle Noodle Pickle Pretzel Tamale Samosa Biscuit
        Burrito Pizza Slice Hotdog Burger Falafel Dumpling Ramen Curry Sushi Mochi Muffin Cookie Fudge Toffee
        Popcorn Corndog Arepa Pierogi Satay Pho Boba Latte Cocoa Soda Lemon Mango Peach Cherry Bun Toast Gravy
        Salsa Nugget Kimchi
        """
    )
    private val sky = words(
        """
        Moon Star Sun Comet Nova Orbit Meteor Planet Dusk Dawn Aurora Nebula Galaxy Cosmos Quasar Pulsar Eclipse
        Zenith Halo Cloud Rainbow Sky Mars Venus Saturn Pluto Luna Rocket Night
        """
    )
    private val street = words(
        """
        Lamp Curb Bench Sign Alley Stoop Kiosk Mural Awning Gutter Bridge Tram Bus Hydrant Lantern Corner Block
        Plaza Market Avenue Dock Rooftop Taxi Cab Subway Metro Bike Scooter Puddle Brick Cobble Fence Gate Arch
        Fountain Statue Meter Booth Cart Stall Siren Poster Sticker Manhole Drain Pole Tower Window Ladder
        """
    )
    private val tunes = words(
        """
        Banjo Fiddle Drum Kazoo Horn Tuba Bongo Riff Jig Chord Ballad Cymbal Guitar Piano Flute Harp Lute Sax
        Cello Oboe Bass Bell Whistle Organ Ukulele Trumpet Song Tune Beat Groove Rhythm Melody Encore Chorus
        Verse Tempo Echo Vinyl Record Mixtape
        """
    )
    private val roles = words(
        """
        Mayor Keeper Piper Poet Busker Vendor Drifter Juggler Ranger Captain Baron Bandit Wizard Rogue Knight
        Pirate Sheriff Duke Queen King Prince Chef Judge Hermit Monk Sage Scout Pilot Rider Dancer Singer
        Painter Prophet Ghost Goblin Gremlin Rascal Scamp Champ Boss Chief Hero Maestro Mystic Oracle Nomad
        """
    )
    private val places = words(
        """
        Stoop Curb Alley Corner Block Plaza Market Avenue Docks Rooftop Street Square Bridge Park Pier Station
        Subway Gutter Fountain Diner Arcade Bazaar Lane Road Harbor Garden Night Moon Stars Sky
        """
    )
    private val critterFlocks = words(
        """
        Crows Cats Foxes Rats Owls Moths Bats Toads Gulls Pigeons Possums Sparrows Crickets Beetles Raccoons
        Mice Dogs Pups Frogs Snails Bees Ants Ravens Ducks Geese Wolves
        """
    )
    private val skyFlocks = words(
        """
        Stars Comets Planets Clouds Meteors Moons
        """
    )
    private val eatsHeaps = words(
        """
        Tacos Donuts Churros Pickles Noodles Waffles Pretzels Nachos Fries Bagels Dumplings
        """
    )

    // verbs
    private val verbs = words(
        """
        Chase Mind Feed Ride Catch Count Hum Roam Follow Find Hunt Ask Fear Love Hug Greet Wake Join Chart Paint
        Toast Free Watch Seek Meet Beat Jam Rock
        """
    )

    // unions a slot draws from
    private val adjectives = (moods + glow + tastes + sizes + colors).distinct()
    private val nouns = (critters + eats + sky + street + tunes).distinct()
    private val things = (eats + sky + street + tunes).distinct()
    private val flocks = critterFlocks + skyFlocks + eatsHeaps

    private val templates = listOf(
        listOf(adjectives, nouns),                                                // NeonPigeon
        listOf(listOf("The"), adjectives, nouns),                                 // TheSlyRaccoon
        listOf(things, critters),                                                 // CurbCrow
        listOf(roles, listOf("Of"), listOf("The"), places),                       // MayorOfTheStoop
        listOf(verbs, listOf("The"), (nouns + flocks).distinct()),                // ChaseTheMoon, FeedTheCrows
        listOf(things, roles),                                                    // TacoBaron
        listOf(nouns, listOf("And"), nouns),                                      // BanjoAndOwl
        listOf(verbs, listOf("The"), adjectives, (nouns + flocks).distinct()),    // ChaseTheNeonMoon
    )

    /** Denser templates, held back until the drawn ones run short of free names. */
    private val reserveTemplates = listOf(
        listOf(adjectives, things, critters),                                     // NeonCurbCrow
        listOf(adjectives, things, roles),                                        // FuzzyTacoBaron
        listOf(adjectives, critters, roles),                                      // SlyOwlWizard
        listOf(adjectives, roles, listOf("Of"), places),                          // SlyMayorOfDocks
    )

    private val templateWeights = templates.map { tallyNames(it) }

    /**
     * Rolls a name of at most [MAX_ROLL_LENGTH] letters, drawing a template by the share of names it can make, and
     * joins its words in [case].
     */
    fun rollUsername(case: UsernameCase, random: Random = Random): Username {
        while (true) {
            val words = drawTemplate(random).map { it.random(random) }
            if (words.sumOf { it.length } <= MAX_ROLL_LENGTH) return joinWords(words, case).toUsername()
        }
    }

    private fun joinWords(words: List<String>, case: UsernameCase) = when (case) {
        UsernameCase.Pascal -> words.joinToString("")
        UsernameCase.Snake -> words.joinToString("_") { it.lowercase() }
        UsernameCase.Kebab -> words.joinToString("-") { it.lowercase() }
    }

    private fun drawTemplate(random: Random): List<List<String>> {
        var pick = random.nextInt(templateWeights.sum())
        templates.forEachIndexed { index, template ->
            pick -= templateWeights[index]
            if (pick < 0) return template
        }
        error("pick exceeds the total weight")
    }

    /** Counts the names [template] can make within [MAX_ROLL_LENGTH], by convolving the word lengths of its slots. */
    private fun tallyNames(template: List<List<String>>): Int {
        var counts = IntArray(MAX_ROLL_LENGTH + 1).also { it[0] = 1 }
        template.forEach { slot ->
            val next = IntArray(MAX_ROLL_LENGTH + 1)
            counts.forEachIndexed { length, count ->
                slot.forEach { word ->
                    val joined = length + word.length
                    if (count > 0 && joined <= MAX_ROLL_LENGTH) next[joined] += count
                }
            }
            counts = next
        }
        return counts.sum()
    }

    private fun words(text: String) = text.trim().split(Regex("""\s+"""))
}

/** Rolls a username in [case] that no one has taken, or the last roll when [ROLL_TRIES] rolls are all taken. */
suspend fun SessionService.rollAvailableUsername(case: UsernameCase): Username {
    repeat(ROLL_TRIES - 1) {
        val username = UsernameRoller.rollUsername(case)
        if (!checkUsernameExists(username)) return username
    }
    return UsernameRoller.rollUsername(case)
}
