package streetlight.server.api

import kampfire.api.Username
import streetlight.model.Api
import streetlight.model.music.Beats
import streetlight.model.music.Chroma
import streetlight.model.music.Interval
import streetlight.model.music.Key
import streetlight.model.music.MelodyNote
import streetlight.model.music.MelodyTrack
import streetlight.model.music.Meter
import streetlight.model.music.Mode
import streetlight.model.music.Music
import streetlight.model.music.MusicId
import streetlight.model.music.MusicShareContent
import streetlight.model.music.NotationId
import streetlight.model.music.Phrase
import streetlight.model.music.Section
import streetlight.model.music.SectionId
import streetlight.model.music.ShareStatus
import streetlight.model.music.Song
import streetlight.model.music.SongId
import streetlight.model.music.TrackId
import streetlight.server.toDataOrThrow
import streetlight.server.toProblemOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class MusicApiTest : ApiTest() {

    @Test
    fun `a star shares a music and a signed-out user reads it whole`() {
        val content = contentOf("Wagon Wheel", "Old Crow Medicine Show")
        runApiTest {
            registerUser("alice")
            signInAs("alice")
            postApi(Api.Musics.Share, content).toDataOrThrow()
        }
        // a client of its own, which holds no session
        runApiTest {
            assertEquals(content.copy(username = Username("alice")), readShare(content))
        }
    }

    @Test
    fun `a music shared as private keeps its notation off the server`() = runApiTest {
        val content = contentOf("Wagon Wheel", "Old Crow Medicine Show").copy(shareStatus = ShareStatus.Private)
        registerUser("alice")
        signInAs("alice")
        postApi(Api.Musics.Share, content).toDataOrThrow()

        val shared = readShare(content)
        assertEquals(content.song, shared?.song)
        assertEquals(content.music.bpm, shared?.music?.bpm)
        assertEquals(emptyList(), shared?.tracks, "its tracks should stay on the device")
        assertEquals(emptyList(), shared?.music?.sections, "its sections should stay on the device")
    }

    @Test
    fun `a public music made private loses its notation on the server`() = runApiTest {
        val content = contentOf("Wagon Wheel", "Old Crow Medicine Show")
        registerUser("alice")
        signInAs("alice")
        postApi(Api.Musics.Share, content).toDataOrThrow()

        postApi(Api.Musics.Share, content.copy(shareStatus = ShareStatus.Private)).toDataOrThrow()

        val shared = readShare(content)
        assertEquals(ShareStatus.Private, shared?.shareStatus)
        assertEquals(emptyList(), shared?.tracks)
        assertEquals(emptyList(), shared?.music?.arrangement)
    }

    @Test
    fun `a star syncs a music after changing its tempo and tracks`() = runApiTest {
        val content = contentOf("Wagon Wheel", "Old Crow Medicine Show")
        registerUser("alice")
        signInAs("alice")
        postApi(Api.Musics.Share, content).toDataOrThrow()
        val (first, second) = content.tracks
        val added = trackOf(content.music.musicId, "Harmony")
        val changed = content.copy(
            music = content.music.copy(bpm = 148, trackOrder = listOf(added.trackId, second.trackId)),
            tracks = listOf(added, second),
        )

        postApi(Api.Musics.Share, changed).toDataOrThrow()

        val shared = readShare(content)
        assertEquals(148, shared?.music?.bpm)
        assertEquals(listOf(added, second), shared?.tracks, "${first.name} was removed, and the rest should keep their order")
    }

    @Test
    fun `a star cannot change the music of another star`() = runApiTest {
        val content = contentOf("Wagon Wheel", "Old Crow Medicine Show")
        registerUser("alice")
        signInAs("alice")
        postApi(Api.Musics.Share, content).toDataOrThrow()

        registerUser("bob")
        signInAs("bob")
        postApi(Api.Musics.Share, content.copy(music = content.music.copy(name = "Taken"), tracks = emptyList())).toProblemOrThrow()

        assertEquals(content.copy(username = Username("alice")), readShare(content), "the music should stay as alice shared it")
    }

    @Test
    fun `two stars who share the same song share one song, however they spell it`() = runApiTest {
        val first = contentOf("Don't Stop Believin'", "Journey")
        val second = contentOf("dont stop  believin", "JOURNEY")
        val other = contentOf("Don't Stop Believin'", "Glee Cast")
        registerUser("alice")
        signInAs("alice")
        postApi(Api.Musics.Share, first).toDataOrThrow()
        registerUser("bob")
        signInAs("bob")
        postApi(Api.Musics.Share, second).toDataOrThrow()
        postApi(Api.Musics.Share, other).toDataOrThrow()

        assertEquals(first.song, readShare(second)?.song)
        assertEquals(first.song.songId, readShare(second)?.music?.songId, "the music should name the song the server holds")
        assertNotEquals(first.song.songId, readShare(other)?.song?.songId, "another artist's recording is another song")
    }

    @Test
    fun `a signed-out user cannot share a music`() = runApiTest {
        val content = contentOf("Wagon Wheel", "Old Crow Medicine Show")

        postApi(Api.Musics.Share, content).toProblemOrThrow()

        assertNull(readShare(content))
    }

    @Test
    fun `a music of a song without an artist is not shared`() = runApiTest {
        val content = contentOf("Wagon Wheel", " ")
        registerUser("alice")
        signInAs("alice")

        postApi(Api.Musics.Share, content).toProblemOrThrow()

        assertNull(readShare(content))
    }

    private suspend fun ApiTestScope.readShare(content: MusicShareContent) =
        getApi(Api.Musics.Read, content.music.musicId).toDataOrThrow()

    private fun contentOf(title: String, artist: String): MusicShareContent {
        val musicId = MusicId.random()
        val song = Song(SongId.random(), title, artist)
        val verse = Section(SectionId.random(), "Verse", 4)
        val tracks = listOf(trackOf(musicId, "Melody", verse), trackOf(musicId, "Bass", verse))
        val music = Music(
            musicId = musicId,
            songId = song.songId,
            name = "Campfire",
            key = Key(Chroma.of(9), Mode.Major),
            meter = Meter(4, 4),
            bpm = 72,
            capo = 2,
            sections = listOf(verse),
            arrangement = listOf(verse.sectionId, verse.sectionId),
            trackOrder = tracks.map { it.trackId },
        )
        return MusicShareContent(song, music, tracks, ShareStatus.Public)
    }

    private fun trackOf(musicId: MusicId, name: String, section: Section? = null): MelodyTrack {
        val phrase = Phrase(NotationId.random(), null, listOf(MelodyNote(Interval(4), Beats.of(4)), MelodyNote(null, Beats.of(12))))
        return MelodyTrack(
            trackId = TrackId.random(),
            musicId = musicId,
            name = name,
            notations = listOf(phrase),
            arrangements = emptyList(),
            sections = section?.let { mapOf(it.sectionId to phrase.notationId) }.orEmpty(),
        )
    }
}
