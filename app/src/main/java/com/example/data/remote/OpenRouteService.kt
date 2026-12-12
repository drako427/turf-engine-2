package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.data.catalog.ComputedRouteData
import com.example.data.catalog.GeoPoint
import com.example.data.catalog.RouteTrackingEngine
import com.example.data.catalog.RouteTravelMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

private interface OpenRouteDirectionsApi {
  @POST("v2/directions/{profile}/geojson")
  suspend fun getDirectionsGeoJson(
    @Path("profile") profile: String,
    @Header("Authorization") apiKey: String,
    @Body request: OrsDirectionsRequest,
  ): OrsFeatureCollectionDto
}

data class OrsDirectionsRequest(
  val coordinates: List<List<Double>>,
)

data class OrsFeatureCollectionDto(
  val features: List<OrsFeatureDto> = emptyList(),
)

data class OrsFeatureDto(
  val geometry: OrsGeometryDto? = null,
  val properties: OrsPropertiesDto? = null,
)

data class OrsGeometryDto(
  val coordinates: List<List<Double>> = emptyList(),
)

data class OrsPropertiesDto(
  val summary: OrsSummaryDto? = null,
)

data class OrsSummaryDto(
  val distance: Double = 0.0,
  val duration: Double = 0.0,
)

data class FetchedOrsRoute(
  val points: List<GeoPoint>,
  val totalDistanceMeters: Double,
  val totalDurationSeconds: Double,
)

data class RouteCacheKey(
  val startLatGrid: Int,
  val startLonGrid: Int,
  val turfId: String,
  val mode: RouteTravelMode,
)

enum class OrsFailureReason {
  MISSING_OR_INVALID_KEY,
  NO_ROAD_FOUND,
  NO_INTERNET,
  OTHER,
}

class OrsRateLimitedException(
  val retryAfterMs: Long,
) : RuntimeException(OpenRouteService.FRIENDLY_RATE_LIMIT_ERROR)

class OrsRouteUnavailableException(
  val reason: OrsFailureReason = OrsFailureReason.OTHER,
  val isNetworkError: Boolean = reason == OrsFailureReason.NO_INTERNET,
) : RuntimeException(
    when (reason) {
      OrsFailureReason.NO_ROAD_FOUND -> OpenRouteService.FRIENDLY_NO_ROAD_ERROR
      OrsFailureReason.NO_INTERNET -> OpenRouteService.FRIENDLY_NO_INTERNET_ERROR
      OrsFailureReason.MISSING_OR_INVALID_KEY,
      OrsFailureReason.OTHER -> OpenRouteService.FRIENDLY_ROUTE_ERROR
    }
  )

/**
 * Stateful OpenRouteService coordinator with 5-minute route caching and escalating
 * backoff on HTTP 429 rate-limit responses (60s -> 120s -> 240s -> 300s).
 * Never stores, exposes, or logs the API key or user coordinates.
 */
internal class OpenRouteCoordinator(
  private val clock: () -> Long = { System.currentTimeMillis() },
  private val cacheTtlMs: Long = RouteTrackingEngine.ROUTE_CACHE_TTL_MS,
  private val baseRateLimitPauseMs: Long = RouteTrackingEngine.RATE_LIMIT_BASE_PAUSE_MS,
  private val maxRateLimitPauseMs: Long = RouteTrackingEngine.RATE_LIMIT_MAX_PAUSE_MS,
  private val logger: (String) -> Unit = {},
  private val fetcher: suspend (GeoPoint, GeoPoint, RouteTravelMode, String) -> FetchedOrsRoute,
) {
  private data class CachedEntry(
    val route: ComputedRouteData,
    val cachedAtMillis: Long,
  )

  private val cacheLock = Any()
  private var lastCacheEntry: Pair<RouteCacheKey, CachedEntry>? = null
  private var consecutiveRateLimits: Int = 0
  private var rateLimitPausedUntilMillis: Long = 0L

  fun isRateLimitPaused(nowMillis: Long = clock()): Boolean =
    synchronized(cacheLock) { nowMillis < rateLimitPausedUntilMillis }

  fun remainingPauseMillis(nowMillis: Long = clock()): Long =
    synchronized(cacheLock) { (rateLimitPausedUntilMillis - nowMillis).coerceAtLeast(0L) }

  fun clearRateLimitAndCache() {
    synchronized(cacheLock) {
      lastCacheEntry = null
      consecutiveRateLimits = 0
      rateLimitPausedUntilMillis = 0L
    }
  }

  suspend fun getRoute(
    turfId: String,
    turfName: String,
    start: GeoPoint,
    destination: GeoPoint,
    mode: RouteTravelMode,
    apiKey: String,
    ignoreCache: Boolean = false,
  ): Result<ComputedRouteData> {
    val now = clock()
    val gridKey = buildCacheKey(start, turfId, mode)

    if (!ignoreCache) {
      val cached =
        synchronized(cacheLock) {
          val entry = lastCacheEntry
          if (entry != null &&
            entry.first == gridKey &&
            (now - entry.second.cachedAtMillis) < cacheTtlMs
          ) {
            entry.second.route
          } else {
            null
          }
        }
      if (cached != null) {
        return Result.success(cached)
      }
    }

    val pausedRemaining = remainingPauseMillis(now)
    if (pausedRemaining > 0L) {
      logger("OpenRouteService request skipped: rate-limit pause active (${pausedRemaining / 1000L}s left)")
      return Result.failure(OrsRateLimitedException(pausedRemaining))
    }

    val cleanKey = apiKey.trim()
    if (cleanKey.isEmpty() || cleanKey == PLACEHOLDER_KEY) {
      val keyProblem = if (cleanKey.isEmpty()) "empty" else "placeholder"
      logger("OpenRouteService key invalid: OPENROUTESERVICE_API_KEY is $keyProblem in BuildConfig")
      return Result.failure(
        OrsRouteUnavailableException(reason = OrsFailureReason.MISSING_OR_INVALID_KEY)
      )
    }

    return try {
      val fetched = fetcher(start, destination, mode, cleanKey)
      if (fetched.points.size < 2) {
        logger("OpenRouteService returned insufficient route geometry (< 2 points)")
        Result.failure(OrsRouteUnavailableException(reason = OrsFailureReason.OTHER))
      } else {
        val computed =
          ComputedRouteData(
            turfId = turfId,
            turfName = turfName,
            destination = destination,
            mode = mode,
            points = fetched.points,
            totalDistanceMeters = fetched.totalDistanceMeters,
            totalDurationSeconds = fetched.totalDurationSeconds,
            isStraightLineFallback = false,
            fetchedAtMillis = clock(),
          )
        synchronized(cacheLock) {
          consecutiveRateLimits = 0
          rateLimitPausedUntilMillis = 0L
          lastCacheEntry = gridKey to CachedEntry(computed, computed.fetchedAtMillis)
        }
        Result.success(computed)
      }
    } catch (rateLimited: OrsRateLimitedException) {
      val pauseMs = recordRateLimitAndComputePause(clock())
      logger("OpenRouteService rate limit reached (pausing ${pauseMs / 1000L}s)")
      Result.failure(OrsRateLimitedException(pauseMs))
    } catch (http: HttpException) {
      val code = http.code()
      if (code == 429) {
        val pauseMs = recordRateLimitAndComputePause(clock())
        logger("OpenRouteService HTTP 429 rate limit reached (pausing ${pauseMs / 1000L}s)")
        Result.failure(OrsRateLimitedException(pauseMs))
      } else {
        val reason = classifyHttpFailure(http)
        Result.failure(OrsRouteUnavailableException(reason = reason))
      }
    } catch (_: IOException) {
      logger("OpenRouteService network failure: no internet or timeout")
      Result.failure(OrsRouteUnavailableException(reason = OrsFailureReason.NO_INTERNET))
    } catch (e: Exception) {
      logger("OpenRouteService unexpected failure (${e::class.simpleName})")
      Result.failure(OrsRouteUnavailableException(reason = OrsFailureReason.OTHER))
    }
  }

  private fun classifyHttpFailure(http: HttpException): OrsFailureReason {
    val code = http.code()
    if (code == 401 || code == 403) {
      logger("OpenRouteService authentication failed (HTTP $code); check OPENROUTESERVICE_API_KEY")
      return OrsFailureReason.MISSING_OR_INVALID_KEY
    }
    // Inspect error body in memory only — never log raw body since ORS error messages can echo coordinates.
    val rawBody = runCatching { http.response()?.errorBody()?.string() }.getOrNull().orEmpty()
    val noRoutableRoad =
      code == 404 ||
        rawBody.contains("routable point", ignoreCase = true) ||
        rawBody.contains("\"code\":2010") ||
        rawBody.contains("\"code\": 2010") ||
        rawBody.contains("\"code\":2009") ||
        rawBody.contains("\"code\": 2009")
    if (noRoutableRoad) {
      logger("OpenRouteService could not find a routable road nearby (HTTP $code)")
      return OrsFailureReason.NO_ROAD_FOUND
    }
    logger("OpenRouteService HTTP error (status=$code)")
    return OrsFailureReason.OTHER
  }

  private fun recordRateLimitAndComputePause(nowMillis: Long): Long =
    synchronized(cacheLock) {
      consecutiveRateLimits += 1
      val shift = (consecutiveRateLimits - 1).coerceIn(0, 4)
      val pauseMs = minOf(maxRateLimitPauseMs, baseRateLimitPauseMs * (1L shl shift))
      rateLimitPausedUntilMillis = nowMillis + pauseMs
      pauseMs
    }

  companion object {
    const val PLACEHOLDER_KEY = "YOUR_OPENROUTESERVICE_API_KEY"

    fun buildCacheKey(start: GeoPoint, turfId: String, mode: RouteTravelMode): RouteCacheKey =
      RouteCacheKey(
        startLatGrid = (start.latitude * 1000.0).roundToInt(),
        startLonGrid = (start.longitude * 1000.0).roundToInt(),
        turfId = turfId,
        mode = mode,
      )
  }
}

object OpenRouteService {
  private const val TAG = "OpenRouteService"
  const val DEFAULT_BASE_URL = "https://api.heigit.org/openrouteservice/"
  const val FRIENDLY_ROUTE_ERROR = "Can't load the route right now"
  const val FRIENDLY_NO_ROAD_ERROR = "No road route found near this spot"
  const val FRIENDLY_RATE_LIMIT_ERROR = "Route limit reached — try again in a minute"
  const val FRIENDLY_NO_INTERNET_ERROR = "No internet connection"

  internal fun resolvedBaseUrl(configuredRaw: String = BuildConfig.OPENROUTESERVICE_BASE_URL): String {
    val trimmed = configuredRaw.trim()
    val base =
      if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) trimmed
      else DEFAULT_BASE_URL
    return if (base.endsWith("/")) base else "$base/"
  }

  fun friendlyMessage(error: Throwable?): String =
    when (error) {
      is OrsRateLimitedException -> FRIENDLY_RATE_LIMIT_ERROR
      is OrsRouteUnavailableException ->
        when (error.reason) {
          OrsFailureReason.NO_ROAD_FOUND -> FRIENDLY_NO_ROAD_ERROR
          OrsFailureReason.NO_INTERNET -> FRIENDLY_NO_INTERNET_ERROR
          OrsFailureReason.MISSING_OR_INVALID_KEY,
          OrsFailureReason.OTHER -> FRIENDLY_ROUTE_ERROR
        }
      else -> FRIENDLY_ROUTE_ERROR
    }

  private val moshi: Moshi by lazy {
    Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  }

  // No HttpLoggingInterceptor installed so Authorization headers and coordinates are never logged.
  private val okHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(15, TimeUnit.SECONDS)
      .addInterceptor { chain ->
        val req =
          chain.request()
            .newBuilder()
            .header("Accept", "application/geo+json, application/json")
            .header("Content-Type", "application/json")
            .build()
        chain.proceed(req)
      }
      .build()
  }

  private val api: OpenRouteDirectionsApi by lazy {
    Retrofit.Builder()
      .baseUrl(resolvedBaseUrl())
      .client(okHttpClient)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(OpenRouteDirectionsApi::class.java)
  }

  private val coordinator =
    OpenRouteCoordinator(
      logger = { msg -> runCatching { Log.w(TAG, msg) } },
    ) { start, end, mode, apiKey ->
      val response =
        api.getDirectionsGeoJson(
          profile = mode.orsProfile,
          apiKey = apiKey,
          request =
            OrsDirectionsRequest(
              coordinates =
                listOf(
                  listOf(start.longitude, start.latitude),
                  listOf(end.longitude, end.latitude),
                )
            ),
        )
      val feature =
        response.features.firstOrNull()
          ?: throw OrsRouteUnavailableException(reason = OrsFailureReason.OTHER)
      val rawCoords =
        feature.geometry?.coordinates.orEmpty()
      val points =
        rawCoords.mapNotNull { pair ->
          if (pair.size >= 2) GeoPoint(latitude = pair[1], longitude = pair[0]) else null
        }
      val summary = feature.properties?.summary
      val dist = summary?.distance ?: 0.0
      val dur = summary?.duration ?: 0.0
      FetchedOrsRoute(
        points = points,
        totalDistanceMeters = dist,
        totalDurationSeconds = dur,
      )
    }

  suspend fun fetchRoute(
    turfId: String,
    turfName: String,
    start: GeoPoint,
    destination: GeoPoint,
    mode: RouteTravelMode,
    ignoreCache: Boolean = false,
  ): Result<ComputedRouteData> =
    withContext(Dispatchers.IO) {
      coordinator.getRoute(
        turfId = turfId,
        turfName = turfName,
        start = start,
        destination = destination,
        mode = mode,
        apiKey = BuildConfig.OPENROUTESERVICE_API_KEY,
        ignoreCache = ignoreCache,
      )
    }

  fun isRateLimitPaused(): Boolean = coordinator.isRateLimitPaused()
}
