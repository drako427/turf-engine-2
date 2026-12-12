package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.catalog.ComputedRouteData
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.catalog.GambianSlotTimeHelper
import com.example.data.catalog.LiveTurfBadgeState
import com.example.data.catalog.RouteProgressSnapshot
import com.example.data.catalog.RouteTrackingEngine
import com.example.data.catalog.RouteTravelMode
import com.example.data.catalog.ServerClock
import com.example.data.catalog.TurfLiveStatusInfo
import com.example.data.catalog.TurfPhotoCompressor
import com.example.data.model.OsmPitch
import com.example.data.model.OsmPlaceSuggestion
import com.example.data.model.TurfDaySchedule
import com.example.data.model.TurfListing
import com.example.data.model.TurfSlot
import com.example.data.model.TurfVenue
import com.example.data.remote.AppErrorMapper
import com.example.ui.components.FootballBrandLogo
import com.example.ui.components.FootballOsmMap
import com.example.ui.components.MapRouteOverlay
import com.example.ui.components.MapTileConfig
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.rememberOsmMapController
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.EmeraldOpen
import com.example.ui.theme.GoldTrophy
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.ActiveMapRouteState
import com.example.ui.viewmodel.OsmMapState
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay

private val VerifiedBlue = Color(0xFF38BDF8)
private val RouteBlue = Color(0xFF2563EB)
private val StatusLiveOrange = Color(0xFFF97316)
private val StatusLiveAmber = Color(0xFFF59E0B)
private val StatusLiveRed = Color(0xFFEF4444)
private val StatusLiveGrey = Color(0xFF9CA3AF)

private sealed interface MapLocationIssue {
  val message: String

  data class PermissionDenied(
    override val message: String =
      "Location permission denied. Allow location in Settings to show your blue dot."
  ) : MapLocationIssue

  data class GpsDisabled(
    override val message: String =
      "Phone GPS / location is off. Turn on location services to show your blue dot."
  ) : MapLocationIssue

  data class FixUnavailable(
    override val message: String
  ) : MapLocationIssue
}

private fun checkHasAnyLocationPermission(context: Context): Boolean {
  val fine =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED
  val coarse =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED
  return fine || coarse
}

private fun checkHasFineLocationPermission(context: Context): Boolean =
  ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
    PackageManager.PERMISSION_GRANTED

private fun checkDeviceLocationEnabled(context: Context): Boolean {
  val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
  return runCatching { LocationManagerCompat.isLocationEnabled(lm) }.getOrDefault(false)
}

@Composable
fun PlayMapScreen(
  searchQuery: String,
  selectedFilter: String,
  selectedTurfId: String,
  favoriteTurfIds: Set<String>,
  unreadNotificationsCount: Int,
  osmState: OsmMapState,
  verifiedListings: List<TurfListing>,
  todaySchedulesByTurf: Map<String, TurfDaySchedule?> = emptyMap(),
  routeState: ActiveMapRouteState = ActiveMapRouteState(),
  onSearchQueryChange: (String) -> Unit,
  onSelectFilter: (String) -> Unit,
  onSelectTurf: (String) -> Unit,
  onSelectOsmPitch: (String) -> Unit,
  onSelectOsmPlace: (OsmPlaceSuggestion) -> Unit,
  onViewportBoundsChanged: (south: Double, west: Double, north: Double, east: Double) -> Unit,
  onUseDeviceCoordinates:
    (lat: Double, lon: Double, label: String, isGps: Boolean, moveCamera: Boolean) -> Unit,
  onLocationDeniedFallback: () -> Unit,
  onEnsureOsmPitchesLoaded: () -> Unit,
  onCollectTurfSlots: suspend (String) -> Unit,
  onOpenTurfDetail: (TurfVenue) -> Unit,
  onHostChallengeAtPitch: (String) -> Unit,
  onToggleFavoriteTurf: (TurfVenue, Boolean) -> Unit,
  onOpenNotifications: () -> Unit,
  onOpenTournaments: () -> Unit,
  onOpenTeams: () -> Unit,
  onSelectRouteTravelMode: (RouteTravelMode, TurfListing?, Boolean, Double?, Double?) -> Unit =
    { _, _, _, _, _ -> },
  onShowRoute: (TurfListing, Boolean, Double?, Double?) -> Unit = { _, _, _, _ -> },
  onRouteLocationTick: (Double, Double) -> Unit = { _, _ -> },
  onClearRoute: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val mapController = rememberOsmMapController()
  val filters =
    remember {
      buildList {
        add("All Turfs")
        add("Nearby")
        if (MapTileConfig.ENABLE_OSM_PITCHES) add("OSM Pitches")
        add("Tournaments")
        add("Teams")
      }
    }
  var showPlacesDropdown by remember { mutableStateOf(false) }
  var hasRequestedLocationOnOpen by rememberSaveable { mutableStateOf(false) }
  var hasAutoFramedTurfs by rememberSaveable { mutableStateOf(false) }

  var hasAnyLocationPermission by remember {
    mutableStateOf(checkHasAnyLocationPermission(context))
  }
  var hasFineLocationPermission by remember {
    mutableStateOf(checkHasFineLocationPermission(context))
  }
  var isGpsEnabled by remember { mutableStateOf(checkDeviceLocationEnabled(context)) }
  var liveLocation by remember { mutableStateOf<Location?>(null) }
  var locationIssue by remember { mutableStateOf<MapLocationIssue?>(null) }

  // Only verified turfs with valid saved non-(0,0) coordinates
  val validVerifiedListings =
    remember(verifiedListings) {
      verifiedListings.filter {
        it.verificationStatus == "verified" && it.hasValidCoordinates()
      }
    }

  fun refreshPermissionAndGpsState() {
    hasAnyLocationPermission = checkHasAnyLocationPermission(context)
    hasFineLocationPermission = checkHasFineLocationPermission(context)
    isGpsEnabled = checkDeviceLocationEnabled(context)

    when {
      !hasAnyLocationPermission -> {
        locationIssue = MapLocationIssue.PermissionDenied()
        onLocationDeniedFallback()
      }
      !isGpsEnabled -> {
        locationIssue = MapLocationIssue.GpsDisabled()
        onLocationDeniedFallback()
      }
      else -> {
        if (locationIssue is MapLocationIssue.PermissionDenied ||
          locationIssue is MapLocationIssue.GpsDisabled
        ) {
          locationIssue = null
        }
      }
    }
  }

  // Re-check permissions and device GPS state whenever user returns from Settings
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        refreshPermissionAndGpsState()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val isRouteActive = routeState.route != null

  @SuppressLint("MissingPermission")
  fun requestSingleGpsFix(forceCenterCamera: Boolean) {
    if (!checkHasAnyLocationPermission(context)) {
      locationIssue = MapLocationIssue.PermissionDenied()
      onLocationDeniedFallback()
      return
    }
    if (!checkDeviceLocationEnabled(context)) {
      isGpsEnabled = false
      locationIssue = MapLocationIssue.GpsDisabled()
      onLocationDeniedFallback()
      return
    }
    val priority =
      if ((forceCenterCamera || isRouteActive) && checkHasFineLocationPermission(context)) {
        Priority.PRIORITY_HIGH_ACCURACY
      } else {
        Priority.PRIORITY_BALANCED_POWER_ACCURACY
      }
    runCatching {
      val client = LocationServices.getFusedLocationProviderClient(context)
      if (!forceCenterCamera && liveLocation == null) {
        client.lastLocation.addOnSuccessListener { cached ->
          if (cached != null && liveLocation == null) {
            liveLocation = cached
            locationIssue = null
            onUseDeviceCoordinates(
              cached.latitude,
              cached.longitude,
              "Your Location",
              true,
              false,
            )
            if (!hasAutoFramedTurfs && !isRouteActive && validVerifiedListings.isNotEmpty()) {
              hasAutoFramedTurfs =
                mapController.focusOnTurfsAndLocation(
                  turfs = validVerifiedListings,
                  playerLocation = cached,
                  fallbackLat = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
                  fallbackLon = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
                )
            }
          }
        }
      }
      client
        .getCurrentLocation(priority, null)
        .addOnSuccessListener { location ->
          if (location != null) {
            liveLocation = location
            locationIssue = null
            onUseDeviceCoordinates(
              location.latitude,
              location.longitude,
              "Your Location",
              true,
              false,
            )
            if (forceCenterCamera) {
              mapController.recenterToBlueDot(location)
            } else if (!hasAutoFramedTurfs && !isRouteActive && validVerifiedListings.isNotEmpty()) {
              hasAutoFramedTurfs =
                mapController.focusOnTurfsAndLocation(
                  turfs = validVerifiedListings,
                  playerLocation = location,
                  fallbackLat = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
                  fallbackLon = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
                )
            }
          } else if (liveLocation == null) {
            locationIssue =
              MapLocationIssue.FixUnavailable(
                "Could not get a GPS fix yet. Check that Location Services are enabled and have signal."
              )
          }
        }
        .addOnFailureListener { err ->
          locationIssue =
            MapLocationIssue.FixUnavailable(
              AppErrorMapper.toUserMessage(err, "PlayMap", "getCurrentLocation")
            )
        }
    }.onFailure { err ->
      locationIssue =
        MapLocationIssue.FixUnavailable(
          AppErrorMapper.toUserMessage(err, "PlayMap", "accessLocationServices")
        )
    }
  }

  val locationPermissionsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      permissions ->
      val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
      val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      hasFineLocationPermission = fineGranted
      hasAnyLocationPermission = fineGranted || coarseGranted
      isGpsEnabled = checkDeviceLocationEnabled(context)

      if (!hasAnyLocationPermission) {
        locationIssue = MapLocationIssue.PermissionDenied()
        onLocationDeniedFallback()
      } else if (!isGpsEnabled) {
        locationIssue = MapLocationIssue.GpsDisabled()
        onLocationDeniedFallback()
      } else {
        locationIssue = null
        requestSingleGpsFix(forceCenterCamera = false)
      }
    }

  // Ask for fine + coarse location together when the map opens
  LaunchedEffect(Unit) {
    if (MapTileConfig.ENABLE_OSM_PITCHES) {
      onEnsureOsmPitchesLoaded()
    }
    hasAnyLocationPermission = checkHasAnyLocationPermission(context)
    hasFineLocationPermission = checkHasFineLocationPermission(context)
    isGpsEnabled = checkDeviceLocationEnabled(context)

    if (hasAnyLocationPermission) {
      if (!isGpsEnabled) {
        locationIssue = MapLocationIssue.GpsDisabled()
        onLocationDeniedFallback()
      } else {
        locationIssue = null
        requestSingleGpsFix(forceCenterCamera = false)
      }
    } else if (!hasRequestedLocationOnOpen) {
      hasRequestedLocationOnOpen = true
      locationPermissionsLauncher.launch(
        arrayOf(
          Manifest.permission.ACCESS_FINE_LOCATION,
          Manifest.permission.ACCESS_COARSE_LOCATION,
        )
      )
    } else {
      locationIssue = MapLocationIssue.PermissionDenied()
      onLocationDeniedFallback()
    }
  }

  // Stop route tracking & background route jobs whenever the user leaves the map screen (battery).
  DisposableEffect(Unit) {
    onDispose {
      onClearRoute()
    }
  }

  // Continuous GPS updates: 10s balanced-power idle for the blue dot, 4s active while navigating a route.
  DisposableEffect(hasAnyLocationPermission, hasFineLocationPermission, isGpsEnabled, isRouteActive) {
    if (!hasAnyLocationPermission || !isGpsEnabled) {
      onDispose {}
    } else {
      val client = LocationServices.getFusedLocationProviderClient(context)
      val priority =
        if (isRouteActive && hasFineLocationPermission) Priority.PRIORITY_HIGH_ACCURACY
        else Priority.PRIORITY_BALANCED_POWER_ACCURACY
      val request =
        if (isRouteActive) {
          LocationRequest.Builder(priority, 4000L)
            .setMinUpdateIntervalMillis(2500L)
            .setMinUpdateDistanceMeters(2f)
            .build()
        } else {
          LocationRequest.Builder(priority, 10000L)
            .setMinUpdateIntervalMillis(5000L)
            .setMinUpdateDistanceMeters(5f)
            .build()
        }

      val callback =
        object : LocationCallback() {
          override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            liveLocation = loc
            locationIssue = null
            onUseDeviceCoordinates(
              loc.latitude,
              loc.longitude,
              "Your Location",
              true,
              false,
            )
          }
        }

      @SuppressLint("MissingPermission")
      val started =
        runCatching {
          client.lastLocation.addOnSuccessListener { cached ->
            if (cached != null && liveLocation == null) {
              liveLocation = cached
              locationIssue = null
              onUseDeviceCoordinates(
                cached.latitude,
                cached.longitude,
                "Your Location",
                true,
                false,
              )
            }
          }
          client.requestLocationUpdates(request, callback, Looper.getMainLooper())
          true
        }.onFailure { err ->
          locationIssue =
            MapLocationIssue.FixUnavailable(
              AppErrorMapper.toUserMessage(err, "PlayMap", "liveLocationUpdates")
            )
        }.getOrDefault(false)

      onDispose {
        if (started) {
          runCatching { client.removeLocationUpdates(callback) }
        }
      }
    }
  }

  // Feed live GPS coordinates to the active route tracker for ETA fade, 60m off-route, and 40m arrival
  val activeRouteTurfId = routeState.route?.turfId
  LaunchedEffect(
    liveLocation?.latitude,
    liveLocation?.longitude,
    hasAnyLocationPermission,
    isGpsEnabled,
    activeRouteTurfId,
  ) {
    val loc = liveLocation ?: return@LaunchedEffect
    if (hasAnyLocationPermission && isGpsEnabled && activeRouteTurfId != null) {
      onRouteLocationTick(loc.latitude, loc.longitude)
    }
  }

  // Fit the MapLibre camera to the entire route when a new route is loaded
  LaunchedEffect(routeState.fitNonce, mapController.isMapReady) {
    val activeRoute = routeState.route ?: return@LaunchedEffect
    if (mapController.isMapReady && routeState.fitNonce != 0L) {
      mapController.focusOnRoute(activeRoute.points)
    }
  }

  // Auto-frame verified turfs once both map and listings are ready so icons are immediately visible
  LaunchedEffect(mapController.isMapReady, validVerifiedListings.size, liveLocation != null, isRouteActive) {
    if (mapController.isMapReady && !hasAutoFramedTurfs && !isRouteActive && validVerifiedListings.isNotEmpty()) {
      hasAutoFramedTurfs =
        mapController.focusOnTurfsAndLocation(
          turfs = validVerifiedListings,
          playerLocation = liveLocation,
          fallbackLat = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
          fallbackLon = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
        )
    }
  }

  // Timeout check: if permission + GPS are ON, never fail silently if no fix arrives within 8s
  LaunchedEffect(hasAnyLocationPermission, isGpsEnabled, liveLocation == null) {
    if (hasAnyLocationPermission && isGpsEnabled && liveLocation == null) {
      delay(8000L)
      if (liveLocation == null && checkDeviceLocationEnabled(context)) {
        locationIssue =
          MapLocationIssue.FixUnavailable(
            "GPS signal not found yet. Enable high-accuracy location or move outdoors."
          )
      }
    }
  }

  val showRealDistance = hasAnyLocationPermission && isGpsEnabled && osmState.usingLiveGps

  val filteredTurfs =
    remember(
      searchQuery,
      selectedFilter,
      osmState.playerAnchorLat,
      osmState.playerAnchorLon,
      showRealDistance,
      validVerifiedListings,
    ) {
      if (selectedFilter == "OSM Pitches") {
        emptyList()
      } else {
        validVerifiedListings.filter { turf ->
          val matchesQuery =
            searchQuery.isBlank() ||
              turf.name.contains(searchQuery, ignoreCase = true) ||
              turf.area.contains(searchQuery, ignoreCase = true) ||
              turf.city.contains(searchQuery, ignoreCase = true)
          val distKm =
            GambianFootballCatalog.haversineDistanceKmExact(
              osmState.playerAnchorLat,
              osmState.playerAnchorLon,
              turf.latitude,
              turf.longitude,
            )
          val matchesFilter =
            when (selectedFilter) {
              "Nearby" -> if (showRealDistance) distKm <= 5.0 else distKm <= 10.0
              else -> true
            }
          matchesQuery && matchesFilter
        }
      }
    }

  // Skip OSM pitches that directly overlap a verified Football Hub turf (< 90m)
  val filteredOsmPitches =
    remember(searchQuery, osmState.osmPitches, validVerifiedListings) {
      if (!MapTileConfig.ENABLE_OSM_PITCHES) {
        emptyList()
      } else {
        osmState.osmPitches.filter { pitch ->
          val matchesQuery =
            searchQuery.isBlank() ||
              pitch.name.contains(searchQuery, ignoreCase = true) ||
              pitch.area.contains(searchQuery, ignoreCase = true) ||
              pitch.surface.contains(searchQuery, ignoreCase = true)
          val overlapsVerifiedTurf =
            validVerifiedListings.any { turf ->
              GambianFootballCatalog.haversineDistanceKmExact(
                pitch.latitude,
                pitch.longitude,
                turf.latitude,
                turf.longitude,
              ) < 0.09
            }
          matchesQuery && !overlapsVerifiedTurf
        }
      }
    }

  val activeOsmPitch: OsmPitch? =
    remember(osmState.selectedOsmPitchId, filteredOsmPitches, selectedFilter) {
      if (!MapTileConfig.ENABLE_OSM_PITCHES) {
        null
      } else {
        val explicit =
          osmState.selectedOsmPitchId?.let { id ->
            filteredOsmPitches.firstOrNull { it.id == id }
          }
        explicit ?: if (selectedFilter == "OSM Pitches") filteredOsmPitches.firstOrNull() else null
      }
    }

  val activeTurf: TurfListing? =
    remember(selectedTurfId, filteredTurfs, validVerifiedListings) {
      filteredTurfs.firstOrNull { it.id == selectedTurfId }
        ?: filteredTurfs.firstOrNull()
        ?: validVerifiedListings.firstOrNull()
    }

  // Observe live slots only for the active previewed verified turf
  LaunchedEffect(activeTurf?.id) {
    val turfId = activeTurf?.id ?: return@LaunchedEffect
    onCollectTurfSlots(turfId)
  }

  var nowMillis by remember { mutableLongStateOf(ServerClock.nowMillis()) }
  LaunchedEffect(activeTurf?.id) {
    if (activeTurf == null) return@LaunchedEffect
    while (true) {
      delay(1000L)
      nowMillis = ServerClock.nowMillis()
    }
  }

  val todayIso = remember(nowMillis / 60_000L) { GambianSlotTimeHelper.todayIsoDateGmt(nowMillis) }
  val activeTurfLiveStatus: TurfLiveStatusInfo? =
    remember(activeTurf, todaySchedulesByTurf, todayIso, nowMillis) {
      val turf = activeTurf ?: return@remember null
      GambianSlotTimeHelper.computeLiveStatusFromSchedule(
        openTimeRaw = turf.effectiveOpenTime(),
        closeTimeRaw = turf.effectiveCloseTime(),
        isOpen = turf.isOpen,
        dateIso = todayIso,
        daySchedule = todaySchedulesByTurf[turf.id],
        fallbackTodaySlots = emptyList(),
        nowMillis = nowMillis,
      )
    }

  Column(
    modifier = modifier.fillMaxSize().background(ObsidianBlack).statusBarsPadding()
  ) {
    // Top Brand + Search Bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FootballBrandLogo(size = 34.dp)
      Spacer(modifier = Modifier.width(6.dp))
      Column {
        Text(
          text = "Football",
          style =
            MaterialTheme.typography.labelLarge.copy(
              fontWeight = FontWeight.Bold,
              lineHeight = 14.sp,
            ),
          color = TextPrimary,
        )
        Text(
          text = "Hub",
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontWeight = FontWeight.Bold,
              lineHeight = 12.sp,
            ),
          color = CrimsonRed,
        )
      }
      Spacer(modifier = Modifier.width(10.dp))

      // Search input pill with OSM Nominatim place autocomplete
      Surface(
        color = ObsidianCard,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.weight(1f).height(42.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = "Search turfs or Gambian places",
            tint = TextSecondary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (searchQuery.isEmpty()) {
              Text(
                text = "Search turfs, Gambian areas...",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            BasicTextField(
              value = searchQuery,
              onValueChange = {
                onSearchQueryChange(it)
                showPlacesDropdown = it.trim().length >= 2
              },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
              cursorBrush = SolidColor(CrimsonRed),
              modifier = Modifier.fillMaxWidth().testTag("play_search_input"),
            )
          }
          if (osmState.isSearchingPlaces) {
            CircularProgressIndicator(
              color = CrimsonRed,
              strokeWidth = 2.dp,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
          }
          if (searchQuery.isNotEmpty()) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Clear search",
              tint = TextSecondary,
              modifier =
                Modifier.size(18.dp)
                  .clip(CircleShape)
                  .clickable {
                    onSearchQueryChange("")
                    showPlacesDropdown = false
                  },
            )
          }
        }
      }

      Spacer(modifier = Modifier.width(6.dp))
      Box {
        IconButton(onClick = onOpenNotifications, modifier = Modifier.size(38.dp)) {
          Icon(
            imageVector = Icons.Filled.NotificationsNone,
            contentDescription = "Notifications",
            tint = TextPrimary,
          )
        }
        if (unreadNotificationsCount > 0) {
          Box(
            modifier =
              Modifier.align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(CrimsonRed)
          )
        }
      }
    }

    // Filter Chips Row
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 14.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      filters.forEach { filter ->
        val isSelected = selectedFilter == filter
        val chipAccent =
          if (filter == "OSM Pitches" && isSelected) Color(0xFF16A34A)
          else if (isSelected) CrimsonRed
          else ObsidianCard
        val chipBorder =
          if (filter == "OSM Pitches" && isSelected) EmeraldOpen
          else if (isSelected) CrimsonGlow
          else ObsidianBorder
        Surface(
          color = chipAccent,
          shape = RoundedCornerShape(50),
          border = BorderStroke(1.dp, chipBorder),
          modifier =
            Modifier.clip(RoundedCornerShape(50))
              .clickable {
                when (filter) {
                  "Tournaments" -> onOpenTournaments()
                  "Teams" -> onOpenTeams()
                  else -> {
                    if (filter == "Nearby" && !hasAnyLocationPermission) {
                      locationPermissionsLauncher.launch(
                        arrayOf(
                          Manifest.permission.ACCESS_FINE_LOCATION,
                          Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                      )
                    }
                    onSelectFilter(filter)
                  }
                }
              }
              .testTag("map_filter_$filter"),
        ) {
          Text(
            text = filter,
            style =
              MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
              ),
            color = if (isSelected) Color.White else TextSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    // Interactive OpenStreetMap MapLibre Container + Floating Overlays
    val mapRouteOverlay =
      remember(routeState.route, routeState.progress, routeState.fitNonce) {
        val active = routeState.route
        if (active == null) {
          MapRouteOverlay()
        } else {
          val progress = routeState.progress
          MapRouteOverlay(
            travelledPoints = progress?.travelledPoints.orEmpty(),
            remainingPoints = progress?.remainingPoints?.ifEmpty { active.points } ?: active.points,
            fullBoundsPoints = active.points,
            isStraightLineFallback = active.isStraightLineFallback,
            fitNonce = routeState.fitNonce,
          )
        }
      }

    Box(modifier = Modifier.fillMaxSize()) {
      FootballOsmMap(
        turfs = filteredTurfs,
        osmPitches = filteredOsmPitches,
        selectedTurfId = activeTurf?.id,
        selectedOsmPitchId = activeOsmPitch?.id,
        initialCenterLat = osmState.playerAnchorLat,
        initialCenterLon = osmState.playerAnchorLon,
        hasLocationPermission = hasAnyLocationPermission,
        isGpsEnabled = isGpsEnabled,
        liveLocation = liveLocation,
        cameraTarget = osmState.cameraTarget,
        routeOverlay = mapRouteOverlay,
        controller = mapController,
        onSelectTurf = onSelectTurf,
        onSelectOsmPitch = onSelectOsmPitch,
        onViewportBoundsChanged = onViewportBoundsChanged,
        onLocationComponentFailure = { reason ->
          locationIssue = MapLocationIssue.FixUnavailable(reason)
        },
        modifier = Modifier.fillMaxSize().testTag("play_osm_map"),
      )

      // Top-left Live OpenStreetMap Data Badge + Attribution
      Column(
        modifier =
          Modifier.align(Alignment.TopStart)
            .padding(start = 12.dp, end = 12.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (MapTileConfig.ENABLE_OSM_PITCHES) {
            Surface(
              color = ObsidianCard.copy(alpha = 0.90f),
              shape = RoundedCornerShape(50),
              border = BorderStroke(1.dp, ObsidianBorder),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (osmState.isLoadingPitches) {
                  CircularProgressIndicator(
                    color = EmeraldOpen,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(12.dp),
                  )
                } else {
                  Box(
                    modifier =
                      Modifier.size(8.dp)
                        .clip(CircleShape)
                        .background(EmeraldOpen)
                  )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text =
                    if (osmState.isLoadingPitches) "Syncing OSM pitches..."
                    else "OSM • ${filteredOsmPitches.size} pitches",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = TextPrimary,
                )
              }
            }
          }

          Surface(
            color = ObsidianBlack.copy(alpha = 0.78f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(0.5.dp, ObsidianBorder),
          ) {
            Text(
              text = "© OpenStreetMap",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = TextMuted,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            )
          }
        }

        // Small non-blocking banner whenever permission is denied, GPS is off, or location fails
        locationIssue?.let { issue ->
          LocationStatusIssueBanner(
            issue = issue,
            onEnableLocation = {
              when (issue) {
                is MapLocationIssue.PermissionDenied -> openAppLocationSettings(context)
                is MapLocationIssue.GpsDisabled,
                is MapLocationIssue.FixUnavailable -> openDeviceLocationSettings(context)
              }
            },
          )
        }
      }

      // Nominatim Gambian Place Autocomplete Dropdown
      androidx.compose.animation.AnimatedVisibility(
        visible = showPlacesDropdown && osmState.placeSuggestions.isNotEmpty(),
        modifier =
          Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
      ) {
        Surface(
          color = ObsidianCardElevated.copy(alpha = 0.97f),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth().shadow(14.dp, RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text(
              text = "OpenStreetMap Places (The Gambia)",
              style = MaterialTheme.typography.labelSmall,
              color = GoldTrophy,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
            osmState.placeSuggestions.take(4).forEachIndexed { index, suggestion ->
              if (index > 0) {
                HorizontalDivider(color = ObsidianBorder, thickness = 0.5.dp)
              }
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable {
                      showPlacesDropdown = false
                      onSelectOsmPlace(suggestion)
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Filled.Public,
                  contentDescription = null,
                  tint = CrimsonRed,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = suggestion.shortName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${suggestion.areaType} • ${suggestion.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }

      // Map zoom / focus turfs / recenter controls on right edge
      Column(
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .padding(end = 12.dp)
            .offset(y = (-42).dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MapControlButton(
          icon = Icons.Filled.SportsSoccer,
          desc = "Show verified turfs",
          onClick = {
            if (selectedFilter == "OSM Pitches") {
              onSelectFilter("All Turfs")
            }
            mapController.focusOnTurfs(
              turfs = filteredTurfs.ifEmpty { validVerifiedListings },
              fallbackLat = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
              fallbackLon = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
            )
          },
        )
        MapControlButton(
          icon = Icons.Filled.MyLocation,
          desc = "Recenter on my blue dot",
          onClick = {
            hasAnyLocationPermission = checkHasAnyLocationPermission(context)
            hasFineLocationPermission = checkHasFineLocationPermission(context)
            isGpsEnabled = checkDeviceLocationEnabled(context)

            when {
              !hasAnyLocationPermission -> {
                locationIssue = MapLocationIssue.PermissionDenied()
                locationPermissionsLauncher.launch(
                  arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                  )
                )
              }
              !isGpsEnabled -> {
                locationIssue = MapLocationIssue.GpsDisabled()
                openDeviceLocationSettings(context)
              }
              else -> {
                val moved = mapController.recenterToBlueDot(liveLocation)
                if (!moved) {
                  requestSingleGpsFix(forceCenterCamera = true)
                }
              }
            }
          },
        )
        MapControlButton(
          icon = Icons.Filled.Add,
          desc = "Zoom in",
          onClick = { mapController.zoomIn() },
        )
        MapControlButton(
          icon = Icons.Filled.Remove,
          desc = "Zoom out",
          onClick = { mapController.zoomOut() },
        )
      }

      // Bottom Floating Active Card (Verified Turf OR OpenStreetMap Community Pitch)
      Column(
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (activeOsmPitch != null) {
          val distKmExact =
            if (showRealDistance) {
              GambianFootballCatalog.haversineDistanceKmExact(
                osmState.playerAnchorLat,
                osmState.playerAnchorLon,
                activeOsmPitch.latitude,
                activeOsmPitch.longitude,
              )
            } else {
              null
            }
          val walkMin = distKmExact?.let { GambianFootballCatalog.estimateWalkMinutes(it) }
          OsmPitchPreviewCard(
            pitch = activeOsmPitch,
            distanceLabel = distKmExact?.let { GambianFootballCatalog.formatDistanceLabel(it) },
            walkMinutes = walkMin,
            onHostChallenge = { onHostChallengeAtPitch(activeOsmPitch.name) },
            onSwitchToVerified = {
              onSelectFilter("All Turfs")
              activeTurf?.let { onSelectTurf(it.id) }
            },
          )
        } else if (activeTurf != null) {
          val turfVenue = activeTurf.toTurfVenue()
          val isFav = favoriteTurfIds.contains(activeTurf.id)
          val distKmExact =
            if (showRealDistance) {
              GambianFootballCatalog.haversineDistanceKmExact(
                osmState.playerAnchorLat,
                osmState.playerAnchorLon,
                activeTurf.latitude,
                activeTurf.longitude,
              )
            } else {
              null
            }
          val walkMin = distKmExact?.let { GambianFootballCatalog.estimateWalkMinutes(it) }
          val statusInfo =
            activeTurfLiveStatus
              ?: GambianSlotTimeHelper.computeLiveStatusForTurf(
                openTimeRaw = activeTurf.effectiveOpenTime(),
                closeTimeRaw = activeTurf.effectiveCloseTime(),
                slotMinutesRaw = activeTurf.effectiveSlotMinutes(),
                isOpen = activeTurf.isOpen,
                todaySlots = emptyList(),
                nowMillis = nowMillis,
              )

          val hasRealPlayerLocation =
            hasAnyLocationPermission && isGpsEnabled && liveLocation != null
          val playerRealLat = if (hasRealPlayerLocation) liveLocation?.latitude else null
          val playerRealLon = if (hasRealPlayerLocation) liveLocation?.longitude else null

          VerifiedTurfPreviewCard(
            turf = activeTurf,
            liveStatus = statusInfo,
            nowMillis = nowMillis,
            distanceLabel = distKmExact?.let { GambianFootballCatalog.formatDistanceLabel(it) },
            walkMinutes = walkMin,
            isFavorited = isFav,
            routeState = routeState,
            onToggleFavorite = { onToggleFavoriteTurf(turfVenue, isFav) },
            onSelectRouteMode = { mode ->
              onSelectRouteTravelMode(
                mode,
                activeTurf,
                hasRealPlayerLocation,
                playerRealLat,
                playerRealLon,
              )
            },
            onShowRoute = {
              onShowRoute(
                activeTurf,
                hasRealPlayerLocation,
                playerRealLat,
                playerRealLon,
              )
            },
            onClearRoute = onClearRoute,
            onOpenDirections = {
              openGoogleMapsDirections(
                context,
                activeTurf.latitude,
                activeTurf.longitude,
                activeTurf.name,
              )
            },
            onOpenDetail = { onOpenTurfDetail(turfVenue) },
          )
        } else {
          EmptyVerifiedTurfsCard(
            hasOsmPitches = filteredOsmPitches.isNotEmpty(),
            onShowOsmPitches = { onSelectFilter("OSM Pitches") },
          )
        }

        // Verified Bookable Turfs summary bar (tap to center on verified turfs)
        val totalDisplayed =
          if (MapTileConfig.ENABLE_OSM_PITCHES) filteredTurfs.size + filteredOsmPitches.size
          else filteredTurfs.size
        Surface(
          color = ObsidianCard.copy(alpha = 0.94f),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, ObsidianBorder),
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(16.dp))
              .clickable {
                if (selectedFilter == "OSM Pitches") {
                  onSelectFilter("All Turfs")
                }
                mapController.focusOnTurfs(
                  turfs = filteredTurfs.ifEmpty { validVerifiedListings },
                  fallbackLat = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.latitude,
                  fallbackLon = GambianFootballCatalog.DEFAULT_GAMBIA_CENTER.longitude,
                )
              },
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f),
            ) {
              Text(
                text = "$totalDisplayed",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (activeOsmPitch != null) EmeraldOpen else CrimsonRed,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text =
                  if (MapTileConfig.ENABLE_OSM_PITCHES) {
                    "${filteredTurfs.size} Bookable • ${filteredOsmPitches.size} OSM around ${osmState.playerAnchorLabel}"
                  } else {
                    "${filteredTurfs.size} Bookable around ${osmState.playerAnchorLabel}"
                  },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (activeOsmPitch == null && activeTurf != null) {
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "D${activeTurf.pricePerHour}/hr",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = EmeraldOpen,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LocationStatusIssueBanner(
  issue: MapLocationIssue,
  onEnableLocation: () -> Unit,
) {
  Surface(
    color = ObsidianCardElevated.copy(alpha = 0.95f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, StatusLiveAmber.copy(alpha = 0.65f)),
    modifier = Modifier.fillMaxWidth().testTag("map_location_issue_banner"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Filled.LocationOff,
        contentDescription = null,
        tint = StatusLiveAmber,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = issue.message,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
        color = TextPrimary,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Button(
        onClick = onEnableLocation,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = CrimsonRed,
            contentColor = Color.White,
          ),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(30.dp).testTag("map_enable_location_button"),
      ) {
        Text(
          text = "Enable location",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
          softWrap = false,
        )
      }
    }
  }
}

private fun openAppLocationSettings(context: Context) {
  val intent =
    Intent(
      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
      Uri.fromParts("package", context.packageName, null),
    )
  runCatching { context.startActivity(intent) }
}

private fun openDeviceLocationSettings(context: Context) {
  val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
  runCatching { context.startActivity(intent) }
}

private fun openGoogleMapsDirections(
  context: Context,
  latitude: Double,
  longitude: Double,
  label: String,
) {
  val encodedLabel = Uri.encode(label)
  val geoIntent =
    Intent(
      Intent.ACTION_VIEW,
      Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)"),
    )
  if (geoIntent.resolveActivity(context.packageManager) != null) {
    context.startActivity(geoIntent)
  } else {
    val webIntent =
      Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://www.google.com/maps/search/?api=1&query=$latitude,$longitude"),
      )
    runCatching { context.startActivity(webIntent) }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VerifiedTurfPreviewCard(
  turf: TurfListing,
  liveStatus: TurfLiveStatusInfo,
  nowMillis: Long,
  distanceLabel: String?,
  walkMinutes: Int?,
  isFavorited: Boolean,
  routeState: ActiveMapRouteState,
  onToggleFavorite: () -> Unit,
  onSelectRouteMode: (RouteTravelMode) -> Unit,
  onShowRoute: () -> Unit,
  onClearRoute: () -> Unit,
  onOpenDirections: () -> Unit,
  onOpenDetail: () -> Unit,
) {
  val coverDataUri = turf.photos.firstOrNull()
  val coverBitmap =
    remember(coverDataUri) {
      coverDataUri?.let { TurfPhotoCompressor.decodeDataUriToImageBitmap(it) }
    }

  val statusColor =
    when (liveStatus.state) {
      LiveTurfBadgeState.FREE_NOW -> EmeraldOpen
      LiveTurfBadgeState.IN_USE -> StatusLiveOrange
      LiveTurfBadgeState.BOOKED_NOW -> StatusLiveAmber
      LiveTurfBadgeState.FULLY_BOOKED -> StatusLiveRed
      LiveTurfBadgeState.CLOSED -> StatusLiveGrey
    }

  val statusSummaryText =
    when (liveStatus.state) {
      LiveTurfBadgeState.FREE_NOW -> "Free now"
      LiveTurfBadgeState.IN_USE -> {
        val untilText = "In use, ${liveStatus.primaryDetail.lowercase()}"
        val endsAt = liveStatus.endsAtMillis
        if (endsAt != null && endsAt > nowMillis) {
          val countdown = GambianSlotTimeHelper.formatCountdownColon(endsAt - nowMillis)
          "$untilText • $countdown left"
        } else {
          untilText
        }
      }
      LiveTurfBadgeState.BOOKED_NOW -> "${liveStatus.headerTag} ${liveStatus.primaryDetail.lowercase()}"
      LiveTurfBadgeState.FULLY_BOOKED -> "Fully booked today"
      LiveTurfBadgeState.CLOSED ->
        if (liveStatus.primaryDetail.equals("Closed for today", ignoreCase = true)) {
          "Closed for today • ${liveStatus.secondaryDetail}"
        } else {
          "Closed • ${liveStatus.primaryDetail}"
        }
    }

  val facilities =
    remember(turf.amenities, turf.primaryFormat) {
      turf.amenities
        .filter { !it.equals(turf.primaryFormat, ignoreCase = true) && it.isNotBlank() }
        .distinct()
        .take(3)
    }

  val activeRouteForTurf = routeState.route?.takeIf { it.turfId == turf.id }
  val headerDistanceDisplay =
    buildTurfCardDistanceHeader(
      area = turf.area,
      city = turf.city,
      straightLineDistanceLabel = distanceLabel,
      straightLineWalkMinutes = walkMinutes,
      activeRoute = activeRouteForTurf,
      progress = if (activeRouteForTurf != null) routeState.progress else null,
    )

  Surface(
    color = ObsidianCard.copy(alpha = 0.96f),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, CrimsonRed.copy(alpha = 0.45f)),
    modifier =
      Modifier.fillMaxWidth()
        .shadow(16.dp, RoundedCornerShape(22.dp))
        .clickable(onClick = onOpenDetail)
        .testTag("map_active_turf_card"),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(92.dp, 86.dp).clip(RoundedCornerShape(14.dp))) {
          if (coverBitmap != null) {
            Image(
              bitmap = coverBitmap,
              contentDescription = turf.name,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Image(
              painter = painterResource(id = R.drawable.img_turf_night),
              contentDescription = turf.name,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
          Surface(
            color = ObsidianBlack.copy(alpha = 0.80f),
            shape = RoundedCornerShape(50),
            border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.65f)),
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = liveStatus.headerTag,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
              )
            }
          }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f),
            ) {
              Text(
                text = turf.name,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
              )
              Spacer(modifier = Modifier.width(4.dp))
              VerifiedBadge(tint = VerifiedBlue)
            }
            IconButton(
              onClick = onToggleFavorite,
              modifier = Modifier.size(32.dp),
            ) {
              Icon(
                imageVector =
                  if (isFavorited) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = "Favorite turf",
                tint = if (isFavorited) CrimsonRed else TextSecondary,
                modifier = Modifier.size(19.dp),
              )
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(statusColor))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = statusSummaryText,
              style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
              color = statusColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Spacer(modifier = Modifier.height(3.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.LocationOn,
              contentDescription = null,
              tint = TextMuted,
              modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(3.dp))
            val locationLine = headerDistanceDisplay.locationLine
            Text(
              text = locationLine,
              style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
              color = TextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            val headerDuration = headerDistanceDisplay.durationLabel
            if (headerDuration != null) {
              Spacer(modifier = Modifier.width(8.dp))
              Icon(
                imageVector =
                  if (headerDistanceDisplay.mode == RouteTravelMode.DRIVE) {
                    Icons.Filled.DirectionsCar
                  } else {
                    Icons.AutoMirrored.Filled.DirectionsWalk
                  },
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(2.dp))
              Text(
                text = headerDuration,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = TextSecondary,
                maxLines = 1,
              )
            }
          }

          Spacer(modifier = Modifier.height(6.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            AmenityMiniPill(turf.primaryFormat)
            facilities.forEach { facility ->
              AmenityMiniPill(facility)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      val isRouteForThisTurf = routeState.route?.turfId == turf.id
      val isLoadingForThisTurf = routeState.isLoading && routeState.statusTurfId == turf.id
      val statusForThisTurf =
        if (routeState.statusTurfId == turf.id) routeState.statusMessage else null

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RouteTravelMode.entries.forEach { mode ->
            val selected = routeState.selectedMode == mode
            Surface(
              color = if (selected) RouteBlue.copy(alpha = 0.22f) else ObsidianCardElevated,
              shape = RoundedCornerShape(18.dp),
              border =
                BorderStroke(
                  width = 1.dp,
                  color = if (selected) RouteBlue else ObsidianBorder,
                ),
              modifier =
                Modifier.heightIn(min = 36.dp)
                  .clip(RoundedCornerShape(18.dp))
                  .clickable(enabled = !isLoadingForThisTurf) { onSelectRouteMode(mode) }
                  .testTag(
                    if (mode == RouteTravelMode.WALK) "map_route_mode_walk"
                    else "map_route_mode_drive"
                  ),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector =
                    if (mode == RouteTravelMode.WALK) Icons.AutoMirrored.Filled.DirectionsWalk
                    else Icons.Filled.DirectionsCar,
                  contentDescription = mode.displayLabel,
                  tint = if (selected) Color(0xFF93C5FD) else TextSecondary,
                  modifier = Modifier.size(15.dp),
                )
                Text(
                  text = mode.displayLabel,
                  style =
                    MaterialTheme.typography.labelMedium.copy(
                      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                  color = if (selected) Color.White else TextSecondary,
                  maxLines = 1,
                )
              }
            }
          }
        }

        if (isRouteForThisTurf) {
          OutlinedButton(
            onClick = onClearRoute,
            border = BorderStroke(1.dp, RouteBlue.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.height(36.dp).testTag("map_clear_route_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Clear route",
              tint = Color(0xFF93C5FD),
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Clear route",
              style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
              color = Color(0xFF93C5FD),
              maxLines = 1,
              softWrap = false,
            )
          }
        } else {
          Button(
            onClick = onShowRoute,
            enabled = !isLoadingForThisTurf,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = RouteBlue,
                contentColor = Color.White,
                disabledContainerColor = RouteBlue.copy(alpha = 0.55f),
                disabledContentColor = Color.White.copy(alpha = 0.85f),
              ),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.height(36.dp).testTag("map_show_route_button"),
          ) {
            if (isLoadingForThisTurf) {
              CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Routing...",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
              )
            } else {
              Icon(
                imageVector = Icons.Filled.NearMe,
                contentDescription = "Show route",
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text(
                text = "Show route",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }
      }

      if (activeRouteForTurf != null) {
        val remainingMeters =
          routeState.progress?.remainingDistanceMeters ?: activeRouteForTurf.totalDistanceMeters
        val remainingSeconds =
          routeState.progress?.remainingDurationSeconds ?: activeRouteForTurf.totalDurationSeconds
        val summaryText =
          RouteTrackingEngine.formatDistanceAndEta(
            distanceMeters = remainingMeters,
            durationSeconds = remainingSeconds,
            mode = activeRouteForTurf.mode,
          )
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
          color =
            if (activeRouteForTurf.isStraightLineFallback) StatusLiveAmber.copy(alpha = 0.14f)
            else RouteBlue.copy(alpha = 0.16f),
          shape = RoundedCornerShape(12.dp),
          border =
            BorderStroke(
              1.dp,
              if (activeRouteForTurf.isStraightLineFallback) StatusLiveAmber.copy(alpha = 0.45f)
              else RouteBlue.copy(alpha = 0.45f),
            ),
          modifier = Modifier.fillMaxWidth().testTag("map_route_summary_text"),
        ) {
          Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            if (!statusForThisTurf.isNullOrBlank()) {
              Text(
                text = statusForThisTurf,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = StatusLiveAmber,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text =
                if (activeRouteForTurf.isStraightLineFallback) "Straight line: $summaryText"
                else summaryText,
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
              color = if (activeRouteForTurf.isStraightLineFallback) TextPrimary else Color(0xFFBFDBFE),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      } else if (!statusForThisTurf.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(6.dp))
        val isArrived = routeState.arrivedBannerVisible
        val bannerColor = if (isArrived) EmeraldOpen else StatusLiveAmber
        Surface(
          color = bannerColor.copy(alpha = 0.15f),
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.50f)),
          modifier = Modifier.fillMaxWidth().testTag("map_route_status_banner"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector =
                if (isArrived) Icons.Filled.CheckCircle else Icons.Filled.LocationOff,
              contentDescription = null,
              tint = bannerColor,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = statusForThisTurf,
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
              color = if (isArrived) EmeraldOpen else TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "D${turf.pricePerHour}/hr",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = EmeraldOpen,
        )

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onOpenDirections,
            border = BorderStroke(1.dp, ObsidianBorder),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.height(36.dp).testTag("map_directions_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Directions,
              contentDescription = "Directions",
              tint = TextPrimary,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = "Directions",
              style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
              color = TextPrimary,
              maxLines = 1,
              softWrap = false,
            )
          }

          Button(
            onClick = onOpenDetail,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = CrimsonRed,
                contentColor = Color.White,
              ),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            modifier = Modifier.height(36.dp).testTag("map_view_details_button"),
          ) {
            Text(
              text = "View",
              style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
              maxLines = 1,
              softWrap = false,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowForward,
              contentDescription = null,
              modifier = Modifier.size(14.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OsmPitchPreviewCard(
  pitch: OsmPitch,
  distanceLabel: String?,
  walkMinutes: Int?,
  onHostChallenge: () -> Unit,
  onSwitchToVerified: () -> Unit,
) {
  Surface(
    color = ObsidianCard.copy(alpha = 0.96f),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.55f)),
    modifier =
      Modifier.fillMaxWidth()
        .shadow(16.dp, RoundedCornerShape(22.dp))
        .testTag("map_active_osm_pitch_card"),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = EmeraldOpen.copy(alpha = 0.16f),
          shape = RoundedCornerShape(50),
          border = BorderStroke(0.5.dp, EmeraldOpen.copy(alpha = 0.5f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Public,
              contentDescription = null,
              tint = EmeraldOpen,
              modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Not on Football Hub yet",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = EmeraldOpen,
            )
          }
        }
        Text(
          text = "Bookable Turfs →",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = CrimsonRed,
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable(onClick = onSwitchToVerified)
              .padding(4.dp),
        )
      }

      Spacer(modifier = Modifier.height(8.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.SportsSoccer,
          contentDescription = null,
          tint = EmeraldOpen,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = pitch.name,
          style = MaterialTheme.typography.titleLarge,
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.height(4.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.LocationOn,
          contentDescription = null,
          tint = TextMuted,
          modifier = Modifier.size(13.dp),
        )
        Spacer(modifier = Modifier.width(3.dp))
        val locationLine =
          if (distanceLabel != null) "$distanceLabel • ${pitch.area}" else pitch.area
        Text(
          text = locationLine,
          style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
          color = TextSecondary,
        )
        if (walkMinutes != null) {
          Spacer(modifier = Modifier.width(8.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(2.dp))
          Text(
            text = "$walkMinutes min",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = TextSecondary,
          )
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          AmenityMiniPill(pitch.surface)
          AmenityMiniPill(if (pitch.isFloodlit) "Floodlit" else "OpenStreetMap")
        }
        Button(
          onClick = onHostChallenge,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = CrimsonRed,
              contentColor = Color.White,
            ),
          shape = RoundedCornerShape(20.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          modifier = Modifier.height(34.dp).testTag("map_osm_host_challenge_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Bolt,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = "Host Challenge",
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    }
  }
}

@Composable
private fun EmptyVerifiedTurfsCard(
  hasOsmPitches: Boolean,
  onShowOsmPitches: () -> Unit,
) {
  Surface(
    color = ObsidianCard.copy(alpha = 0.96f),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier = Modifier.fillMaxWidth().testTag("map_empty_turfs_card"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "No verified turfs nearby yet",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = "Verified bookable turfs pinned by owners will appear here.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
      }
      if (hasOsmPitches) {
        Spacer(modifier = Modifier.width(10.dp))
        OutlinedButton(
          onClick = onShowOsmPitches,
          border = BorderStroke(1.dp, EmeraldOpen.copy(alpha = 0.65f)),
          shape = RoundedCornerShape(20.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text(
            text = "OSM Pitches",
            color = EmeraldOpen,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }
}

@Composable
private fun MapControlButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  desc: String,
  onClick: () -> Unit,
) {
  Surface(
    color = ObsidianCardElevated.copy(alpha = 0.95f),
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, ObsidianBorder),
    modifier =
      Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = desc,
        tint = TextPrimary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
private fun AmenityMiniPill(label: String) {
  Surface(
    color = ObsidianCardElevated,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(0.5.dp, ObsidianBorder),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = TextSecondary,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
    )
  }
}

internal data class CardDistanceHeaderDisplay(
  val locationLine: String,
  val durationLabel: String?,
  val mode: RouteTravelMode,
  val isApprox: Boolean,
)

internal fun buildTurfCardDistanceHeader(
  area: String,
  city: String,
  straightLineDistanceLabel: String?,
  straightLineWalkMinutes: Int?,
  activeRoute: ComputedRouteData?,
  progress: RouteProgressSnapshot?,
): CardDistanceHeaderDisplay {
  val place = area.ifBlank { city }
  if (activeRoute != null) {
    val remainingMeters = progress?.remainingDistanceMeters ?: activeRoute.totalDistanceMeters
    val remainingSeconds = progress?.remainingDurationSeconds ?: activeRoute.totalDurationSeconds
    val distText = RouteTrackingEngine.formatDistanceMeters(remainingMeters)
    val etaMinutes = RouteTrackingEngine.formatEtaMinutes(remainingSeconds)
    val isFallback = activeRoute.isStraightLineFallback
    val distDisplay = if (isFallback) "$distText approx." else distText
    val location = if (place.isNotBlank()) "$distDisplay • $place" else distDisplay
    return CardDistanceHeaderDisplay(
      locationLine = location,
      durationLabel = "$etaMinutes min",
      mode = activeRoute.mode,
      isApprox = isFallback,
    )
  }
  val location =
    when {
      straightLineDistanceLabel != null && place.isNotBlank() ->
        "$straightLineDistanceLabel approx. • $place"
      straightLineDistanceLabel != null -> "$straightLineDistanceLabel approx."
      else -> place
    }
  val duration =
    straightLineWalkMinutes?.let { mins ->
      if (straightLineDistanceLabel == null) "$mins min approx." else "$mins min"
    }
  return CardDistanceHeaderDisplay(
    locationLine = location,
    durationLabel = duration,
    mode = RouteTravelMode.WALK,
    isApprox = straightLineDistanceLabel != null || straightLineWalkMinutes != null,
  )
}

