package com.example.data.catalog

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class RouteTravelMode(
  val orsProfile: String,
  val displayLabel: String,
  val etaSuffix: String,
) {
  WALK(
    orsProfile = "foot-walking",
    displayLabel = "Walk",
    etaSuffix = "on foot",
  ),
  DRIVE(
    orsProfile = "driving-car",
    displayLabel = "Drive",
    etaSuffix = "by car",
  ),
}

data class GeoPoint(
  val latitude: Double,
  val longitude: Double,
)

data class ComputedRouteData(
  val turfId: String,
  val turfName: String,
  val destination: GeoPoint,
  val mode: RouteTravelMode,
  val points: List<GeoPoint>,
  val totalDistanceMeters: Double,
  val totalDurationSeconds: Double,
  val isStraightLineFallback: Boolean = false,
  val fetchedAtMillis: Long = 0L,
)

data class RouteProgressSnapshot(
  val travelledPoints: List<GeoPoint>,
  val remainingPoints: List<GeoPoint>,
  val remainingDistanceMeters: Double,
  val remainingDurationSeconds: Double,
  val distanceFromRouteMeters: Double,
  val distanceToDestinationMeters: Double,
  val hasArrived: Boolean,
  val isOffRoute: Boolean,
)

object RouteTrackingEngine {
  const val OFF_ROUTE_THRESHOLD_METERS = 60.0
  const val ARRIVAL_THRESHOLD_METERS = 40.0
  const val RECALCULATION_COOLDOWN_MS = 30_000L
  const val ROUTE_CACHE_TTL_MS = 5 * 60_000L
  const val RATE_LIMIT_BASE_PAUSE_MS = 60_000L
  const val RATE_LIMIT_MAX_PAUSE_MS = 5 * 60_000L

  private const val EARTH_RADIUS_METERS = 6_371_000.0
  private const val FALLBACK_WALK_SPEED_MPS = 1.35
  private const val FALLBACK_DRIVE_SPEED_MPS = 8.33

  fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val lat1 = Math.toRadians(a.latitude)
    val lat2 = Math.toRadians(b.latitude)
    val sinHalfLat = sin(dLat / 2.0)
    val sinHalfLon = sin(dLon / 2.0)
    val h = sinHalfLat.pow(2) + cos(lat1) * cos(lat2) * sinHalfLon.pow(2)
    val c = 2.0 * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    return EARTH_RADIUS_METERS * c
  }

  fun canRecalculateOffRoute(
    lastRecalcAtMillis: Long?,
    nowMillis: Long,
    cooldownMillis: Long = RECALCULATION_COOLDOWN_MS,
  ): Boolean {
    if (lastRecalcAtMillis == null || lastRecalcAtMillis <= 0L) return true
    return (nowMillis - lastRecalcAtMillis) >= cooldownMillis
  }

  fun buildStraightLineFallback(
    turfId: String,
    turfName: String,
    start: GeoPoint,
    destination: GeoPoint,
    mode: RouteTravelMode,
    nowMillis: Long,
  ): ComputedRouteData {
    val straightMeters = distanceMeters(start, destination).coerceAtLeast(1.0)
    val speed =
      if (mode == RouteTravelMode.WALK) FALLBACK_WALK_SPEED_MPS else FALLBACK_DRIVE_SPEED_MPS
    val estSeconds = (straightMeters / speed).coerceAtLeast(1.0)
    return ComputedRouteData(
      turfId = turfId,
      turfName = turfName,
      destination = destination,
      mode = mode,
      points = listOf(start, destination),
      totalDistanceMeters = straightMeters,
      totalDurationSeconds = estSeconds,
      isStraightLineFallback = true,
      fetchedAtMillis = nowMillis,
    )
  }

  fun evaluateProgress(
    playerLocation: GeoPoint,
    route: ComputedRouteData,
  ): RouteProgressSnapshot {
    val distToDestination = distanceMeters(playerLocation, route.destination)
    val hasArrived = distToDestination <= ARRIVAL_THRESHOLD_METERS
    val pts = route.points

    if (pts.size < 2) {
      val estTotalDist = route.totalDistanceMeters.coerceAtLeast(distToDestination)
      val estRemainSec =
        if (estTotalDist > 0.0) (distToDestination / estTotalDist).coerceIn(0.0, 1.0) * route.totalDurationSeconds
        else 0.0
      return RouteProgressSnapshot(
        travelledPoints = emptyList(),
        remainingPoints = listOf(playerLocation, route.destination),
        remainingDistanceMeters = if (hasArrived) 0.0 else distToDestination,
        remainingDurationSeconds = if (hasArrived) 0.0 else estRemainSec,
        distanceFromRouteMeters = 0.0,
        distanceToDestinationMeters = distToDestination,
        hasArrived = hasArrived,
        isOffRoute = !hasArrived && !route.isStraightLineFallback && distToDestination > OFF_ROUTE_THRESHOLD_METERS,
      )
    }

    // Equirectangular local projection around player latitude for fast, exact meter-level projection
    val refLatRad = Math.toRadians(playerLocation.latitude)
    val metersPerDegLat = 111_320.0
    val metersPerDegLon = (111_320.0 * cos(refLatRad)).coerceAtLeast(1.0)

    fun toLocalX(lon: Double): Double = (lon - playerLocation.longitude) * metersPerDegLon
    fun toLocalY(lat: Double): Double = (lat - playerLocation.latitude) * metersPerDegLat

    var bestSegIndex = 0
    var bestT = 0.0
    var bestDistMeters = Double.MAX_VALUE
    var bestProjected = pts.first()

    for (i in 0 until pts.lastIndex) {
      val a = pts[i]
      val b = pts[i + 1]
      val ax = toLocalX(a.longitude)
      val ay = toLocalY(a.latitude)
      val bx = toLocalX(b.longitude)
      val by = toLocalY(b.latitude)
      val abx = bx - ax
      val aby = by - ay
      val lenSq = abx * abx + aby * aby
      val t =
        if (lenSq <= 1e-9) 0.0
        else ((-(ax) * abx + -(ay) * aby) / lenSq).coerceIn(0.0, 1.0)
      val px = ax + t * abx
      val py = ay + t * aby
      val d = sqrt(px * px + py * py)
      if (d < bestDistMeters) {
        bestDistMeters = d
        bestSegIndex = i
        bestT = t
        bestProjected =
          GeoPoint(
            latitude = a.latitude + t * (b.latitude - a.latitude),
            longitude = a.longitude + t * (b.longitude - a.longitude),
          )
      }
    }

    // Build travelled (behind player) and remaining (ahead) point lists cleanly
    val travelled = mutableListOf<GeoPoint>()
    for (i in 0..bestSegIndex) {
      travelled += pts[i]
    }
    if (bestT > 0.001 || bestSegIndex > 0) {
      val last = travelled.lastOrNull()
      if (last == null || distanceMeters(last, bestProjected) > 0.5) {
        travelled += bestProjected
      }
    }

    val remaining = mutableListOf<GeoPoint>()
    remaining += bestProjected
    for (i in (bestSegIndex + 1) until pts.size) {
      val next = pts[i]
      val last = remaining.last()
      if (distanceMeters(last, next) > 0.5 || i == pts.lastIndex) {
        remaining += next
      }
    }
    if (remaining.size == 1) {
      remaining += pts.last()
    }

    var remainingPolylineMeters = 0.0
    for (i in 0 until remaining.lastIndex) {
      remainingPolylineMeters += distanceMeters(remaining[i], remaining[i + 1])
    }

    val totalMeters = route.totalDistanceMeters.coerceAtLeast(remainingPolylineMeters).coerceAtLeast(1.0)
    val fractionRemaining = (remainingPolylineMeters / totalMeters).coerceIn(0.0, 1.0)
    val remainingDurationSeconds =
      if (hasArrived) 0.0 else route.totalDurationSeconds * fractionRemaining

    val isOffRoute =
      !hasArrived &&
        !route.isStraightLineFallback &&
        bestDistMeters > OFF_ROUTE_THRESHOLD_METERS

    return RouteProgressSnapshot(
      travelledPoints = if (travelled.size >= 2) travelled else emptyList(),
      remainingPoints = if (hasArrived) emptyList() else remaining,
      remainingDistanceMeters = if (hasArrived) 0.0 else remainingPolylineMeters,
      remainingDurationSeconds = remainingDurationSeconds,
      distanceFromRouteMeters = bestDistMeters,
      distanceToDestinationMeters = distToDestination,
      hasArrived = hasArrived,
      isOffRoute = isOffRoute,
    )
  }

  fun formatDistanceMeters(distanceMeters: Double): String {
    val cleanMeters = distanceMeters.coerceAtLeast(0.0)
    return if (cleanMeters < 1000.0) {
      "${cleanMeters.roundToInt()} m"
    } else {
      String.format(Locale.US, "%.1f km", cleanMeters / 1000.0)
    }
  }

  fun formatEtaMinutes(durationSeconds: Double): Int =
    maxOf(1, ((durationSeconds.coerceAtLeast(0.0) + 30.0) / 60.0).toInt())

  fun formatDistanceAndEta(
    distanceMeters: Double,
    durationSeconds: Double,
    mode: RouteTravelMode,
  ): String {
    val distText = formatDistanceMeters(distanceMeters)
    val mins = formatEtaMinutes(durationSeconds)
    return "$distText, $mins min ${mode.etaSuffix}"
  }
}
