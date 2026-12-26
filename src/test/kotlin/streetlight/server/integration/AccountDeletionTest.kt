package streetlight.server.integration

import kampfire.api.EmailAddress
import kampfire.api.Username
import kampfire.api.toMarkdown
import kampfire.model.AccountType
import kampfire.model.Url
import kampfire.model.toUrl
import klutch.db.model.CallerId
import klutch.server.generateToken
import koala.Image
import koala.ImageId
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import streetlight.model.data.CommentId
import streetlight.model.data.EventEdit
import streetlight.model.data.GalaxyId
import streetlight.model.data.ImageFormat
import streetlight.model.data.ImageRecord
import streetlight.model.data.MediaEdit
import streetlight.model.data.NewComment
import streetlight.model.data.SpaceType
import streetlight.model.data.StarId
import streetlight.model.music.Chroma
import streetlight.model.music.Key
import streetlight.model.music.Meter
import streetlight.model.music.Mode
import streetlight.model.music.Music
import streetlight.model.music.MusicId
import streetlight.model.music.MusicShareContent
import streetlight.model.music.ShareStatus
import streetlight.model.music.Song
import streetlight.model.music.SongId
import streetlight.server.DatabaseTest
import streetlight.server.TestServer
import streetlight.server.buildTestServer
import streetlight.server.db.tables.LocationTable
import streetlight.server.db.tables.StarTable
import streetlight.server.model.TestBlobClient
import streetlight.server.plugins.TableDaemon
import streetlight.server.registerStar
import streetlight.server.seedGalaxy
import streetlight.server.seedLocation
import streetlight.server.service.deleteAccount
import streetlight.server.signupRequestOf
import streetlight.server.toDataOrThrow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

class AccountDeletionTest : DatabaseTest() {

    @Test
    fun `a deleted user's event and location stay and name nobody`() = runTest {
        with(server) {
            val userId = registerAlice()
            val location = seedLocation(userId)
            val edit = EventEdit(
                title = "Open Mic Night",
                locationId = location.locationId,
                date = LocalDate(2030, 3, 14),
                startTime = LocalTime(19, 0),
                timeZoneId = "America/Denver",
                isHost = true,
            )
            val event = dao.event.createEvent(CallerId(userId.value), edit) ?: error("event was not created")
            assertEquals(Username("alice"), event.host)

            deleteAccount(userId).toDataOrThrow()

            val storedEvent = assertNotNull(dao.event.readEvent(event.eventId, null), "the event should stay")
            assertNull(storedEvent.host, "the event should not name its host")
            assertNull(storedEvent.scout, "the event should not name its scout")
            val storedLocation = assertNotNull(dao.location.readLocation(location.locationId, null), "the location should stay")
            assertNull(storedLocation.scout, "the location should not name its scout")
        }
    }

    @Test
    fun `a deleted user's media and comments go with them`() = runTest {
        with(server) {
            val userId = registerAlice()
            val galaxyId = seedGalaxy(registerBob())
            val media = dao.media.create(MediaEdit(title = "Poem"), CallerId(userId.value)) ?: error("media was not created")
            val commentId = writeComment(userId, galaxyId, null)
            val ownReplyId = writeComment(userId, galaxyId, commentId)

            deleteAccount(userId).toDataOrThrow()

            assertNull(dao.star.readAccount(userId), "the account should be gone")
            assertNull(dao.media.readMedia(media.slug), "the media should be gone")
            assertNull(dao.talk.readComment(commentId), "the comment should be gone")
            assertNull(dao.talk.readComment(ownReplyId), "the user's reply to themselves should be gone")
        }
    }

    @Test
    fun `a deleted user's comments stay empty where they lead to someone else's reply`() = runTest {
        with(server) {
            val userId = registerAlice()
            val otherId = registerBob()
            val galaxyId = seedGalaxy(otherId)
            val firstId = writeComment(userId, galaxyId, null)
            val secondId = writeComment(userId, galaxyId, firstId)
            val replyId = writeComment(otherId, galaxyId, secondId)

            deleteAccount(userId).toDataOrThrow()

            listOf(firstId, secondId).forEach {
                val comment = assertNotNull(dao.talk.readComment(it), "a comment above the reply should stay")
                assertTrue(comment.isDeleted, "a comment above the reply should be marked deleted")
            }
            val reply = assertNotNull(dao.talk.readComment(replyId), "the reply should stay")
            assertEquals(secondId, reply.parentId, "the reply should keep its place")
            assertEquals("Hello", reply.text.value, "the reply should keep its words")
        }
    }

    @Test
    fun `posts stay without a name when a user chose to leave them`() = runTest {
        with(server) {
            val userId = registerAlice()
            val galaxyId = seedGalaxy(registerBob())
            val media = dao.media.create(MediaEdit(title = "Poem"), CallerId(userId.value)) ?: error("media was not created")
            val commentId = writeComment(userId, galaxyId, null)
            dao.star.setSweepPostsOnDelete(userId, false)

            deleteAccount(userId).toDataOrThrow()

            assertNull(dao.star.readAccount(userId), "the account should be gone")
            val storedMedia = assertNotNull(dao.media.readMedia(media.slug), "the media should stay")
            assertNull(storedMedia.username, "the media should name nobody")
            val comment = assertNotNull(dao.talk.readComment(commentId), "the comment should stay")
            assertNull(comment.username, "the comment should name nobody")
            assertEquals("Hello", comment.text.value, "the comment should keep its words")
        }
    }

    @Test
    fun `an image goes with a deleted user unless a location shows it`() = runTest {
        val blob = TestBlobClient()
        with(buildTestServer(blobClient = blob)) {
            val userId = registerAlice()
            val location = seedLocation(userId)
            val ownImage = seedImage(blob, userId)
            val sharedImage = seedImage(blob, userId)
            dao.media.create(MediaEdit(title = "Photo", image = ownImage), CallerId(userId.value))
            transaction {
                LocationTable.update({ LocationTable.id.eq(location.locationId.value) }) { it[image] = sharedImage }
            }

            deleteAccount(userId).toDataOrThrow()

            assertEquals(setOf(sharedImage.url), blob.files.toSet(), "only the location's image should stay stored")
            assertNull(dao.image.readRecord(assertNotNull(ownImage.imageId)), "the row of a deleted file should be gone")
            assertNotNull(dao.image.readRecord(assertNotNull(sharedImage.imageId)), "the row of the shared file should stay")
        }
    }

    @Test
    fun `the row of an image stays when its file could not be deleted`() = runTest {
        val blob = TestBlobClient(canDelete = { false })
        with(buildTestServer(blobClient = blob)) {
            val userId = registerAlice()
            val image = seedImage(blob, userId)

            deleteAccount(userId).toDataOrThrow()

            assertNull(dao.star.readAccount(userId), "the account should be gone")
            assertNotNull(dao.image.readRecord(assertNotNull(image.imageId)), "the row should stay, so the file can be found")
        }
    }

    @Test
    fun `a song goes with a deleted user unless someone else has a music of it`() = runTest {
        with(server) {
            val userId = registerAlice()
            val otherId = registerBob()
            val ownMusic = shareMusic(userId, "Alice's Song")
            val commonMusic = shareMusic(userId, "Amazing Grace")
            shareMusic(otherId, "Amazing Grace")

            deleteAccount(userId).toDataOrThrow()

            assertNull(dao.music.readShare(ownMusic.music.musicId), "the user's music should be gone")
            assertNull(dao.song.readSong(ownMusic.song.songId), "a song with no music left should be gone")
            assertNotNull(dao.song.readSong(commonMusic.song.songId), "a song someone else plays should stay")
        }
    }

    @Test
    fun `a guest is deleted after thirty idle days, and no one else is`() = runTest {
        with(server) {
            val idleGuestId = registerGuest("idle", idleFor = 31.days)
            val activeGuestId = registerGuest("active", idleFor = 29.days)
            val userId = registerAlice().also { setIdle(it, 400.days) }

            TableDaemon(this).checkGuests(Clock.System.now())

            assertNull(dao.star.readAccount(idleGuestId), "the idle guest should be gone")
            assertNotNull(dao.star.readAccount(activeGuestId), "a guest within the period should stay")
            assertNotNull(dao.star.readAccount(userId), "a registered user should stay, however long idle")
        }
    }

    @Test
    fun `an account is set to sweep its posts from the start`() = runTest {
        with(server) {
            val guestId = registerGuest("casey", idleFor = Duration.ZERO)

            assertTrue(assertNotNull(dao.star.readAccount(guestId)).sweepPostsOnDelete)

            dao.star.setSweepPostsOnDelete(guestId, false)
            assertFalse(assertNotNull(dao.star.readAccount(guestId)).sweepPostsOnDelete)
        }
    }

    private suspend fun TestServer.registerAlice() = registerStar(Username("alice"), EmailAddress("alice@gmail.com"))

    private suspend fun TestServer.registerBob() = registerStar(Username("bob"), EmailAddress("bob@gmail.com"))

    private suspend fun TestServer.registerGuest(name: String, idleFor: Duration): StarId {
        val request = signupRequestOf(username = Username(name), accountType = AccountType.Guest)
        val guestId = StarId(authorizer.createGuestUser(request, generateToken()).toDataOrThrow().value)
        return guestId.also { setIdle(it, idleFor) }
    }

    private fun setIdle(starId: StarId, idleFor: Duration) = transaction {
        StarTable.update({ StarTable.id.eq(starId.value) }) { it[activeAt] = Clock.System.now() - idleFor }
    }

    private suspend fun TestServer.writeComment(starId: StarId, galaxyId: GalaxyId, parentId: CommentId?) =
        dao.talk.writeComment(
            NewComment(galaxyId.value, SpaceType.Galaxy, parentId, "Hello".toMarkdown()),
            CallerId(starId.value),
        )

    private suspend fun TestServer.seedImage(blob: TestBlobClient, starId: StarId): Image {
        val imageId = ImageId.random()
        val url: Url = "https://files.example.com/$imageId-medium.webp".toUrl()
        val image = Image(url = url, imageId = imageId, aspect = 1f)
        val now = Clock.System.now()
        dao.image.create(ImageRecord(imageId, starId, ImageFormat.WEBP, image, now, now))
        blob.files.add(url)
        return image
    }

    /** Shares a music of the song [title] by [starId], returned as the server holds it. */
    private suspend fun TestServer.shareMusic(starId: StarId, title: String): MusicShareContent {
        val song = Song(SongId.random(), title, "Traditional")
        val music = Music(
            musicId = MusicId.random(),
            songId = song.songId,
            name = "Campfire",
            key = Key(Chroma.of(9), Mode.Major),
            meter = Meter(4, 4),
            bpm = 72,
            capo = null,
            sections = emptyList(),
            arrangement = emptyList(),
            trackOrder = emptyList(),
        )
        return dao.music.share(MusicShareContent(song, music, emptyList(), ShareStatus.Public), CallerId(starId.value))
            ?: error("music was not shared: $title")
    }
}
