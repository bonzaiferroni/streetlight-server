package streetlight.server.external

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kampfire.model.GeoPoint
import kotlinx.serialization.json.Json
import streetlight.model.external.OSMCity
import streetlight.model.external.OSMLocation
import streetlight.model.external.OSMQuery
import streetlight.model.external.toOSMCity
import streetlight.server.model.MapReferenceClient

/** Finds places with OpenStreetMap's Nominatim. */
class OSMMapReferenceClient(
    userAgent: String = "Streetlight/1.0"
): MapReferenceClient {
    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }

        defaultRequest {
            headers.append(HttpHeaders.Accept, ContentType.Application.Json.toString())
            headers.append(HttpHeaders.UserAgent, userAgent)
        }
    }

    // Nominatim allows one request a second from us, whoever asks
    private val turn = Mutex()
    private var lastCall = TimeSource.Monotonic.markNow() - 1.seconds

    private suspend fun <T> takeTurn(block: suspend () -> T): T = turn.withLock {
        val wait = 1.seconds - lastCall.elapsedNow()
        if (wait.isPositive()) delay(wait)
        try { block() } finally { lastCall = TimeSource.Monotonic.markNow() }
    }

    override suspend fun search(point: GeoPoint): OSMLocation? = takeTurn {
        client.get("https://nominatim.openstreetmap.org/reverse") {
            url {
                parameters.append("lat", point.lat.toString())
                parameters.append("lon", point.lng.toString())
                parameters.append("format", "jsonv2")
                parameters.append("addressdetails", "1")
            }
        }.body()
    }

    override suspend fun search(query: OSMQuery): List<OSMLocation>? = takeTurn {
        client.get("https://nominatim.openstreetmap.org/search") {
            url {
                query.query?.let { parameters.append("q", it) }
                query.amenity?.let { parameters.append("amenity", it) }
                query.street?.let { parameters.append("street", it) }
                query.city?.let { parameters.append("city", it) }
                query.county?.let { parameters.append("county", it) }
                query.state?.let { parameters.append("state", it) }
                query.country?.let { parameters.append("country", it) }
                query.postalcode?.let { parameters.append("postalcode", it) }
                query.bounds?.let {
                    parameters.append("viewbox", "${it.sw.lng},${it.sw.lat},${it.ne.lng},${it.ne.lat}")
                    parameters.append("bounded", "1")
                }
                parameters.append("format", "jsonv2")
                parameters.append("addressdetails", "1")
                parameters.append("extratags", "1")
                parameters.append("limit", query.limit.toString())
            }
        }.body()
    }

    override suspend fun searchCity(query: String, country: String): List<OSMCity>? =
        search(OSMQuery(city = query, country = country))?.map { it.toOSMCity() }

    override suspend fun readCity(city: String, state: String): OSMCity? =
        search(OSMQuery(city = city, state = state))?.firstOrNull()?.toOSMCity()

    override suspend fun search(city: String, state: String): List<OSMLocation>? =
        search(OSMQuery(city = city, state = state))
}
