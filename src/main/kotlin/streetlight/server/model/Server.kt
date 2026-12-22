package streetlight.server.model

import kabinet.clients.ReplicateClient
import kabinet.clients.ReplicateInput
import kabinet.console.globalConsole
import kabinet.utils.Environment
import kampfire.api.EmailAddress
import kampfire.api.deobfuscateEmailForm
import klutch.gemini.GeminiService
import klutch.gemini.SpeechService
import klutch.server.ProviderScope
import klutch.server.provide
import streetlight.server.hostAddress
import streetlight.server.db.dao.*

class Server(
    provider: ProviderScope,
    override val dao: DaoFacade,
    override val client: ClientFacade,
): ServerScope, ProviderScope by provider {

    override val appEmail = AppEmail (
        "info at streetlight.ing".deobfuscateEmailForm(),
        "support at streetlight.ing".deobfuscateEmailForm(),
    )

    override val hostAddress = provide<Environment>().hostAddress
}

/** The data access object of each table group, as `dao.city`. */
class DaoFacade(
    val location: LocationTableDao = LocationTableDao(),
    val galaxy: GalaxyTableDao = GalaxyTableDao(),
    val star: StarTableDao = StarTableDao(),
    val post: PostTableDao = PostTableDao(),
    val earth: EarthDao = EarthDao(),
    val event: EventTableDao = EventTableDao(),
    val song: SongTableDao = SongTableDao(),
    val music: MusicTableDao = MusicTableDao(song),
    val spark: SparkTableDao = SparkTableDao(),
    val skill: SkillTableDao = SkillTableDao(),
    val request: RequestTableDao = RequestTableDao(),
    val transitRoute: TransitRouteTableDao = TransitRouteTableDao(),
    val city: CityTableDao = CityTableDao(),
    val transitStop: TransitStopTableDao = TransitStopTableDao(),
    val image: ImageTableDao = ImageTableDao(),
    val audio: AudioTableDao = AudioTableDao(),
    val talk: CommentTableDao = CommentTableDao(),
    val omni: OmniTableDao = OmniTableDao(),
    val light: LightTableDao = LightTableDao(),
    val editLog: EditLogTableDao = EditLogTableDao(),
    val quorum: QuorumTableDao = QuorumTableDao(),
    val review: TaskTableDao = TaskTableDao(),
    val media: MediaTableDao = MediaTableDao(),
    val feedback: FeedbackTableDao = FeedbackTableDao(),
    val bug: BugTableDao = BugTableDao(),
    val flag: FlagTableDao = FlagTableDao(),
    val block: BlockTableDao = BlockTableDao(),
    val policy: PolicyDao = PolicyDao(),
    val siteStatus: SiteStatusTableDao = SiteStatusTableDao(),
    val authToken: AuthTokenTableDao = AuthTokenTableDao(),
    val bouncedEmail: BouncedEmailTableDao = BouncedEmailTableDao(),
    val origin: OriginTableDao = OriginTableDao(),
    val lead: LeadTableDao = LeadTableDao(),
    val link: LinkTableDao = LinkTableDao(),
    val parser: ParserTableDao = ParserTableDao(),
    val subdomain: SubdomainTableDao = SubdomainTableDao(),
    val message: MessageTableDao = MessageTableDao(),
    val seller: SellerTableDao = SellerTableDao(),
    val offering: OfferingTableDao = OfferingTableDao(),
    val customer: CustomerTableDao = CustomerTableDao(),
    val payment: PaymentTableDao = PaymentTableDao(),
)

/** The clients of external services. */
class ClientFacade(
    val blob: BlobClient,
    val osm: MapReferenceClient,
    val postmark: EmailClient,
    val payment: PaymentClient,
    val image: ImageClient,
    val audio: AudioClient,
)

/** The site's own email addresses. */
class AppEmail(
    val primary: EmailAddress,
    val support: EmailAddress,
)

class InferenceFacade(
    env: Environment
) {
    private val failedRequestFilter = mutableSetOf<String>()
    private val replicate = ReplicateClient(env.read("REPLICATE_KEY"))
    private val serverIp = env.read("SERVER_IP")
    private val speechPort = env.read("SERVER_PORT")

    @Deprecated("move GeminiService to another package ")
    val gemini = GeminiService(env)
    @Deprecated("move SpeechService to another package ")
    val speech = SpeechService { request ->
        val filename = request.toFilename()
        if (failedRequestFilter.contains(filename)) return@SpeechService null
        val model = "lucataco/orpheus-3b-0.1-ft:79f2a473e6a9720716a473d9b2f2951437dbf91dc02ccb7079fb3d89b881207f"
        val request = ReplicateInput(
            text = request.text,
            voice = request.voice,
            maxNewTokens = 2000
        )
        replicate.requestBytes(
            url = "http://$serverIp:$speechPort/speech",
            input = request
        ).also {
            if (it == null) console.log("holocene unable to generate speech")
        } ?: replicate.requestFileBytes(model, request).also {
            if (it == null) console.log("replicate unable to generate speech").also { failedRequestFilter.add(filename)}
        }
    }
}

private val console = globalConsole.getHandle("StreetlightServer")
