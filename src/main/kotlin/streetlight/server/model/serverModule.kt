package streetlight.server.model

import streetlight.server.service.ConnectionService
import streetlight.server.service.OmniService
import kabinet.utils.Environment
import klutch.db.services.SessionService
import klutch.environment.SystemEnvironment
import klutch.environment.readEnvFromPath
import klutch.environment.readEnvFromPathOrNull
import klutch.server.Authorizer
import org.koin.dsl.module
import klutch.server.ProviderScope
import klutch.server.provide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.bind
import streetlight.server.db.dao.StarSessionDao
import streetlight.server.external.OSMMapReferenceClient
import streetlight.server.external.LogEmailClient
import streetlight.server.external.PostmarkEmailClient
import streetlight.server.BuildMode
import streetlight.server.buildMode
import streetlight.server.external.HttpImageClient
import streetlight.server.external.FfmpegAudioClient
import streetlight.server.external.StripePaymentClient

/** The server's services, one of each. */
val serverModule = module {
    single { SystemEnvironment.fromSystem(readEnvFromPathOrNull()) }
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { DaoFacade() }

    // clients
    single { OSMMapReferenceClient() } bind MapReferenceClient::class
    single { S3BlobClient(get()) } bind BlobClient::class
    // a development build logs its email, so walks and demos send nothing out
    single { if (get<Environment>().buildMode == BuildMode.Development) LogEmailClient() else PostmarkEmailClient(get()) } bind EmailClient::class
    single { StripePaymentClient(get()) } bind PaymentClient::class
    single { HttpImageClient() } bind ImageClient::class
    single { FfmpegAudioClient() } bind AudioClient::class
    single { ClientFacade(get(), get(), get(), get(), get(), get()) }

    // services
    single { StarSessionDao() } bind SessionService::class
    single { ConnectionService() }
    single { Authorizer(get()) }
    single { OmniService(get()) }

    // other
}

val ProviderScope.dao get() = provide<DaoFacade>()
