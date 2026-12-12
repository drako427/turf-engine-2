package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.catalog.GambianFootballCatalog
import com.example.data.model.OsmPitch
import com.example.data.model.TurfListing
import com.example.data.remote.AppErrorMapper
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MapCameraTarget
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import com.example.data.catalog.GeoPoint
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Single source of truth for map tile / vector style configuration across Football Hub. */
object MapTileConfig {
  const val DARK_STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
  const val FALLBACK_OBSIDIAN_STYLE_JSON =
    """{
      "version": 8,
      "name": "FootballHubObsidianFallback",
      "sources": {},
      "layers": [
        {
          "id": "background",
          "type": "background",
          "paint": { "background-color": "#0A0A0E" }
        }
      ]
    }"""
  // Visible at all normal city/neighborhood zooms; only hides when zoomed far out showing whole country
  const val TURF_NAME_LABEL_MIN_ZOOM = 10.0f
  // Master toggle for the Overpass / OSM community pitches layer (keep false unless re-enabled later)
  const val ENABLE_OSM_PITCHES = false
}

internal fun formatMapTurfLabel(name: String, maxChars: Int = 18): String {
  val trimmed = name.trim()
  if (trimmed.length <= maxChars) return trimmed
  return trimmed.take((maxChars - 1).coerceAtLeast(1)).trimEnd() + "…"
}

private const val SOURCE_ROUTE_TRAVELLED = "fh-route-travelled-source"
private const val LAYER_ROUTE_TRAVELLED = "fh-route-travelled-layer"
private const val SOURCE_ROUTE_REMAINING = "fh-route-remaining-source"
private const val LAYER_ROUTE_REMAINING = "fh-route-remaining-layer"
private const val SOURCE_ROUTE_FALLBACK = "fh-route-fallback-source"
private const val LAYER_ROUTE_FALLBACK = "fh-route-fallback-layer"
private const val SOURCE_TURFS = "fh-turfs-source"
private const val LAYER_TURFS = "fh-turfs-layer"
private const val LAYER_TURFS_LABELS = "fh-turfs-labels-layer"
private const val SOURCE_OSM_PITCHES = "fh-osm-pitches-source"
private const val LAYER_OSM_PITCHES = "fh-osm-pitches-layer"

private const val IMG_TURF_SELECTED = "fh_pin_turf_selected"
private const val IMG_TURF_NORMAL = "fh_pin_turf_normal"
private const val IMG_OSM_SELECTED = "fh_pin_osm_selected"
private const val IMG_OSM_NORMAL = "fh_pin_osm_normal"

data class MapRouteOverlay(
  val travelledPoints: List<GeoPoint> = emptyList(),
  val remainingPoints: List<GeoPoint> = emptyList(),
  val fullBoundsPoints: List<GeoPoint> = emptyList(),
  val isStraightLineFallback: Boolean = false,
  val fitNonce: Long = 0L,
)

class OsmMapController {
  internal var map: MapLibreMap? = null
  var isMapReady by mutableStateOf(false)
    internal set

  fun zoomIn() {
    val m = map ?: return
    val targetZoom = (m.cameraPosition.zoom + 1.1).coerceAtMost(18.0)
    m.animateCamera(CameraUpdateFactory.zoomTo(targetZoom), 280)
  }

  fun zoomOut() {
    val m = map ?: return
    val targetZoom = (m.cameraPosition.zoom - 1.1).coerceAtLeast(7.0)
    m.animateCamera(CameraUpdateFactory.zoomTo(targetZoom), 280)
  }

  @SuppressLint("MissingPermission")
  fun recenterToBlueDot(fallbackLocation: Location?): Boolean {
    val m = map ?: return false
    val componentLocation =
      runCatching {
        if (m.locationComponent.isLocationComponentActivated && m.locationComponent.isLocationComponentEnabled) {
          m.locationComponent.lastKnownLocation
        } else {
          null
        }
      }.getOrNull()
    val target = componentLocation ?: fallbackLocation ?: return false
    m.animateCamera(
      CameraUpdateFactory.newCameraPosition(
        CameraPosition.Builder()
          .target(LatLng(target.latitude, target.longitude))
          .zoom(14.5)
          .build()
      ),
      550,
    )
    return true
  }

  fun focusOnTurfs(
    turfs: List<TurfListing>,
    fallbackLat: Double,
    fallbackLon: Double,
  ) {
    val m = map ?: return
    val points =
      turfs
        .filter { it.hasValidCoordinates() }
        .map { LatLng(it.latitude, it.longitude) }
    focusOnPoints(m, points, fallbackLat, fallbackLon)
  }

  fun focusOnTurfsAndLocation(
    turfs: List<TurfListing>,
    playerLocation: Location?,
    fallbackLat: Double,
    fallbackLon: Double,
  ): Boolean {
    val m = map ?: return false
    val turfPoints =
      turfs
        .filter { it.hasValidCoordinates() }
        .map { LatLng(it.latitude, it.longitude) }
    if (turfPoints.isEmpty()) {
      m.animateCamera(
        CameraUpdateFactory.newCameraPosition(
          CameraPosition.Builder()
            .target(LatLng(fallbackLat, fallbackLon))
            .zoom(12.2)
            .build()
        ),
        450,
      )
      return true
    }
    val nearGambiaOrTurf =
      playerLocation != null &&
        (
          GambianFootballCatalog.haversineDistanceKmExact(
            playerLocation.latitude,
            playerLocation.longitude,
            fallbackLat,
            fallbackLon,
          ) <= 50.0 ||
            turfPoints.any { pt ->
              GambianFootballCatalog.haversineDistanceKmExact(
                playerLocation.latitude,
                playerLocation.longitude,
                pt.latitude,
                pt.longitude,
              ) <= 40.0
            }
          )
    val pointsToFrame =
      if (nearGambiaOrTurf && playerLocation != null) {
        turfPoints + LatLng(playerLocation.latitude, playerLocation.longitude)
      } else {
        turfPoints
      }
    focusOnPoints(m, pointsToFrame, fallbackLat, fallbackLon)
    return true
  }

  fun focusOnRoute(points: List<GeoPoint>) {
    val m = map ?: return
    if (points.size < 2) return
    val latLngs = points.map { LatLng(it.latitude, it.longitude) }
    val minLat = latLngs.minOf { it.latitude }
    val maxLat = latLngs.maxOf { it.latitude }
    val minLon = latLngs.minOf { it.longitude }
    val maxLon = latLngs.maxOf { it.longitude }
    if (maxLat - minLat < 0.0005 && maxLon - minLon < 0.0005) {
      val center = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)
      m.animateCamera(
        CameraUpdateFactory.newCameraPosition(
          CameraPosition.Builder().target(center).zoom(15.2).build()
        ),
        550,
      )
      return
    }
    if (m.width > 0f && m.height > 0f) {
      val bounds =
        LatLngBounds.Builder()
          .apply { latLngs.forEach { include(it) } }
          .build()
      m.animateCamera(
        CameraUpdateFactory.newLatLngBounds(bounds, 120, 180, 120, 520),
        600,
      )
    } else {
      val center = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)
      m.animateCamera(
        CameraUpdateFactory.newCameraPosition(
          CameraPosition.Builder().target(center).zoom(13.5).build()
        ),
        550,
      )
    }
  }

  private fun focusOnPoints(
    m: MapLibreMap,
    points: List<LatLng>,
    fallbackLat: Double,
    fallbackLon: Double,
  ) {
    if (points.isEmpty()) {
      m.animateCamera(
        CameraUpdateFactory.newCameraPosition(
          CameraPosition.Builder()
            .target(LatLng(fallbackLat, fallbackLon))
            .zoom(12.2)
            .build()
        ),
        500,
      )
      return
    }
    val minLat = points.minOf { it.latitude }
    val maxLat = points.maxOf { it.latitude }
    val minLon = points.minOf { it.longitude }
    val maxLon = points.maxOf { it.longitude }
    val latSpan = maxLat - minLat
    val lonSpan = maxLon - minLon

    if (points.size == 1 || (latSpan < 0.002 && lonSpan < 0.002)) {
      val center = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)
      m.animateCamera(
        CameraUpdateFactory.newCameraPosition(
          CameraPosition.Builder()
            .target(center)
            .zoom(13.2)
            .build()
        ),
        550,
      )
      return
    }

    if (m.width > 0f && m.height > 0f) {
      val bounds =
        LatLngBounds.Builder()
          .apply { points.forEach { include(it) } }
          .build()
      m.animateCamera(
        CameraUpdateFactory.newLatLngBounds(bounds, 120, 160, 120, 320),
        550,
      )
    } else {
      val center = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)
      m.animateCamera(
        CameraUpdateFactory.newCameraPosition(
          CameraPosition.Builder()
            .target(center)
            .zoom(11.8)
            .build()
        ),
        550,
      )
    }
  }
}

@Composable
fun rememberOsmMapController(): OsmMapController = remember { OsmMapController() }

@Composable
fun FootballOsmMap(
  turfs: List<TurfListing>,
  osmPitches: List<OsmPitch>,
  selectedTurfId: String?,
  selectedOsmPitchId: String?,
  initialCenterLat: Double,
  initialCenterLon: Double,
  hasLocationPermission: Boolean,
  isGpsEnabled: Boolean,
  liveLocation: Location?,
  cameraTarget: MapCameraTarget?,
  routeOverlay: MapRouteOverlay = MapRouteOverlay(),
  controller: OsmMapController,
  onSelectTurf: (String) -> Unit,
  onSelectOsmPitch: (String) -> Unit,
  onViewportBoundsChanged: (south: Double, west: Double, north: Double, east: Double) -> Unit,
  onLocationComponentFailure: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val currentTurfs by rememberUpdatedState(turfs)
  val currentOsmPitches by rememberUpdatedState(osmPitches)
  val currentSelectedTurfId by rememberUpdatedState(selectedTurfId)
  val currentSelectedOsmPitchId by rememberUpdatedState(selectedOsmPitchId)
  val currentRouteOverlay by rememberUpdatedState(routeOverlay)
  val currentHasLocationPermission by rememberUpdatedState(hasLocationPermission)
  val currentIsGpsEnabled by rememberUpdatedState(isGpsEnabled)
  val currentLiveLocation by rememberUpdatedState(liveLocation)
  val currentOnSelectTurf by rememberUpdatedState(onSelectTurf)
  val currentOnSelectOsmPitch by rememberUpdatedState(onSelectOsmPitch)
  val currentOnBoundsChanged by rememberUpdatedState(onViewportBoundsChanged)
  val currentOnLocationComponentFailure by rememberUpdatedState(onLocationComponentFailure)

  val mapInitialized = remember(context) {
    runCatching {
      MapLibre.getInstance(context.applicationContext)
      true
    }.getOrDefault(false)
  }

  if (!mapInitialized) {
    Box(
      modifier = modifier.fillMaxSize().background(ObsidianBlack),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "OpenStreetMap initializing...",
        color = TextSecondary,
      )
    }
    return
  }

  var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
  var isStyleReady by remember { mutableStateOf(false) }
  var styleRevision by remember { mutableIntStateOf(0) }

  val mapView = remember(context) {
    MapView(context).apply {
      onCreate(null)
    }
  }

  DisposableEffect(lifecycleOwner, mapView) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> mapView.onStart()
        Lifecycle.Event.ON_RESUME -> mapView.onResume()
        Lifecycle.Event.ON_PAUSE -> mapView.onPause()
        Lifecycle.Event.ON_STOP -> mapView.onStop()
        Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      runCatching {
        val component = mapLibreMap?.locationComponent
        if (component != null && component.isLocationComponentActivated) {
          component.isLocationComponentEnabled = false
        }
      }
      controller.isMapReady = false
      controller.map = null
      mapView.onDestroy()
    }
  }

  // Sync camera target transitions
  LaunchedEffect(cameraTarget?.nonce, mapLibreMap) {
    val m = mapLibreMap ?: return@LaunchedEffect
    val target = cameraTarget ?: return@LaunchedEffect
    m.animateCamera(
      CameraUpdateFactory.newCameraPosition(
        CameraPosition.Builder()
          .target(LatLng(target.latitude, target.longitude))
          .zoom(target.zoom)
          .build()
      ),
      650,
    )
  }

  // Activate or disable MapLibre's native pulsing blue dot LocationComponent
  LaunchedEffect(isStyleReady, styleRevision, mapLibreMap, hasLocationPermission, isGpsEnabled) {
    if (!isStyleReady) return@LaunchedEffect
    val m = mapLibreMap ?: return@LaunchedEffect
    val style = m.style ?: return@LaunchedEffect
    syncLocationComponent(
      context = context,
      map = m,
      style = style,
      shouldEnable = hasLocationPermission && isGpsEnabled,
      liveLocation = currentLiveLocation,
      onFailure = currentOnLocationComponentFailure,
    )
  }

  // Push fresh FusedLocationProvider fixes directly to MapLibre's LocationComponent blue dot
  LaunchedEffect(isStyleReady, styleRevision, mapLibreMap, liveLocation) {
    if (!isStyleReady || !hasLocationPermission || !isGpsEnabled) return@LaunchedEffect
    val m = mapLibreMap ?: return@LaunchedEffect
    val loc = liveLocation ?: return@LaunchedEffect
    runCatching {
      if (m.locationComponent.isLocationComponentActivated && m.locationComponent.isLocationComponentEnabled) {
        m.locationComponent.forceLocationUpdate(loc)
      }
    }
  }

  // Sync GeoJSON sources whenever pins or style revision change
  LaunchedEffect(
    isStyleReady,
    styleRevision,
    turfs,
    osmPitches,
    selectedTurfId,
    selectedOsmPitchId,
  ) {
    if (!isStyleReady) return@LaunchedEffect
    val style = mapLibreMap?.style ?: return@LaunchedEffect
    installCustomLayers(context, style)
    updateGeoJsonLayers(
      style = style,
      turfs = turfs,
      osmPitches = osmPitches,
      selectedTurfId = selectedTurfId,
      selectedOsmPitchId = selectedOsmPitchId,
    )
    updateRouteLayers(style = style, routeOverlay = routeOverlay)
  }

  // Sync route polyline layers whenever progress/fallback changes
  LaunchedEffect(isStyleReady, styleRevision, routeOverlay) {
    if (!isStyleReady) return@LaunchedEffect
    val style = mapLibreMap?.style ?: return@LaunchedEffect
    installCustomLayers(context, style)
    updateRouteLayers(style = style, routeOverlay = routeOverlay)
  }

  // Fit camera to the whole route whenever a new route is loaded/toggled
  LaunchedEffect(isStyleReady, mapLibreMap, routeOverlay.fitNonce) {
    if (!isStyleReady || routeOverlay.fitNonce <= 0L) return@LaunchedEffect
    if (routeOverlay.fullBoundsPoints.size >= 2) {
      controller.focusOnRoute(routeOverlay.fullBoundsPoints)
    }
  }

  AndroidView(
    modifier = modifier.fillMaxSize(),
    factory = {
      mapView.apply {
        addOnDidFailLoadingMapListener {
          getMapAsync { m ->
            if (m.style == null) {
              m.setStyle(Style.Builder().fromJson(MapTileConfig.FALLBACK_OBSIDIAN_STYLE_JSON)) {
                style ->
                installCustomLayers(context, style)
                updateGeoJsonLayers(
                  style = style,
                  turfs = currentTurfs,
                  osmPitches = currentOsmPitches,
                  selectedTurfId = currentSelectedTurfId,
                  selectedOsmPitchId = currentSelectedOsmPitchId,
                )
                updateRouteLayers(style = style, routeOverlay = currentRouteOverlay)
                syncLocationComponent(
                  context = context,
                  map = m,
                  style = style,
                  shouldEnable = currentHasLocationPermission && currentIsGpsEnabled,
                  liveLocation = currentLiveLocation,
                  onFailure = currentOnLocationComponentFailure,
                )
                isStyleReady = true
                styleRevision += 1
              }
            }
          }
        }
        getMapAsync { m ->
          mapLibreMap = m
          controller.map = m
          controller.isMapReady = true

          m.uiSettings.apply {
            isCompassEnabled = false
            isLogoEnabled = false
            isAttributionEnabled = false
            isRotateGesturesEnabled = true
            isTiltGesturesEnabled = false
          }

          m.cameraPosition =
            CameraPosition.Builder()
              .target(LatLng(initialCenterLat, initialCenterLon))
              .zoom(12.2)
              .build()

          m.setStyle(Style.Builder().fromUri(MapTileConfig.DARK_STYLE_URL)) { style ->
            applyObsidianCrimsonTheme(style)
            installCustomLayers(context, style)
            updateGeoJsonLayers(
              style = style,
              turfs = currentTurfs,
              osmPitches = currentOsmPitches,
              selectedTurfId = currentSelectedTurfId,
              selectedOsmPitchId = currentSelectedOsmPitchId,
            )
            updateRouteLayers(style = style, routeOverlay = currentRouteOverlay)
            syncLocationComponent(
              context = context,
              map = m,
              style = style,
              shouldEnable = currentHasLocationPermission && currentIsGpsEnabled,
              liveLocation = currentLiveLocation,
              onFailure = currentOnLocationComponentFailure,
            )
            isStyleReady = true
            styleRevision += 1
          }

          m.addOnMapClickListener { latLng ->
            val screenPoint = m.projection.toScreenLocation(latLng)
            val turfHit = m.queryRenderedFeatures(screenPoint, LAYER_TURFS).firstOrNull()
            if (turfHit != null) {
              val id = turfHit.getStringProperty("id")
              if (!id.isNullOrBlank()) {
                currentOnSelectTurf(id)
                return@addOnMapClickListener true
              }
            }
            if (MapTileConfig.ENABLE_OSM_PITCHES) {
              val osmHit = m.queryRenderedFeatures(screenPoint, LAYER_OSM_PITCHES).firstOrNull()
              if (osmHit != null) {
                val id = osmHit.getStringProperty("id")
                if (!id.isNullOrBlank()) {
                  currentOnSelectOsmPitch(id)
                  return@addOnMapClickListener true
                }
              }
            }
            false
          }

          m.addOnCameraIdleListener {
            val bounds = m.projection.visibleRegion.latLngBounds
            currentOnBoundsChanged(
              bounds.latitudeSouth,
              bounds.longitudeWest,
              bounds.latitudeNorth,
              bounds.longitudeEast,
            )
          }
        }
      }
    },
  )
}

@SuppressLint("MissingPermission")
private fun syncLocationComponent(
  context: Context,
  map: MapLibreMap,
  style: Style,
  shouldEnable: Boolean,
  liveLocation: Location?,
  onFailure: (String) -> Unit,
) {
  val locationComponent = map.locationComponent
  if (!shouldEnable) {
    runCatching {
      if (locationComponent.isLocationComponentActivated) {
        locationComponent.isLocationComponentEnabled = false
      }
    }
    return
  }

  runCatching {
    if (!locationComponent.isLocationComponentActivated) {
      val options =
        LocationComponentOptions.builder(context)
          .pulseEnabled(true)
          .pulseColor(AndroidColor.parseColor("#38BDF8"))
          .pulseAlpha(0.35f)
          .foregroundTintColor(AndroidColor.parseColor("#2563EB"))
          .backgroundTintColor(AndroidColor.WHITE)
          .accuracyColor(AndroidColor.parseColor("#38BDF8"))
          .accuracyAlpha(0.20f)
          .build()

      val activationOptions =
        LocationComponentActivationOptions.builder(context, style)
          .locationComponentOptions(options)
          .useDefaultLocationEngine(false)
          .build()

      locationComponent.activateLocationComponent(activationOptions)
    }
    locationComponent.isLocationComponentEnabled = true
    locationComponent.renderMode = RenderMode.NORMAL
    locationComponent.cameraMode = CameraMode.NONE
    if (liveLocation != null) {
      locationComponent.forceLocationUpdate(liveLocation)
    }
  }.onFailure { err ->
    onFailure(AppErrorMapper.toUserMessage(err, "PlayMap", "locationComponent"))
  }
}

private fun applyObsidianCrimsonTheme(style: Style) {
  style.layers.forEach { layer ->
    val id = layer.id.lowercase()
    when (layer) {
      is BackgroundLayer -> {
        layer.setProperties(backgroundColor(AndroidColor.parseColor("#0A0A0E")))
      }
      is FillLayer -> {
        when {
          id.contains("water") ->
            layer.setProperties(fillColor(AndroidColor.parseColor("#070B14")))
          id.contains("building") ->
            layer.setProperties(fillColor(AndroidColor.parseColor("#121520")))
          id.contains("park") || id.contains("pitch") || id.contains("grass") || id.contains("wood") ->
            layer.setProperties(fillColor(AndroidColor.parseColor("#0D1813")))
          id.contains("land") ->
            layer.setProperties(fillColor(AndroidColor.parseColor("#0B0D14")))
        }
      }
      is LineLayer -> {
        when {
          id.contains("waterway") ->
            layer.setProperties(lineColor(AndroidColor.parseColor("#0D192B")))
          id.contains("motorway") || id.contains("trunk") || id.contains("primary") ||
            id.contains("highway_major") ->
            layer.setProperties(lineColor(AndroidColor.parseColor("#9B141D")))
          id.contains("secondary") || id.contains("tertiary") || id.contains("road") ||
            id.contains("street") || id.contains("highway") ->
            layer.setProperties(lineColor(AndroidColor.parseColor("#1D2230")))
          id.contains("boundary") ->
            layer.setProperties(lineColor(AndroidColor.parseColor("#3D1418")))
        }
      }
    }
  }
}

private fun installCustomLayers(context: Context, style: Style) {
  val density = context.resources.displayMetrics.density
  if (style.getImage(IMG_TURF_SELECTED) == null) {
    style.addImage(IMG_TURF_SELECTED, createSoccerBallPinBitmap(density, isSelected = true))
    style.addImage(IMG_TURF_NORMAL, createSoccerBallPinBitmap(density, isSelected = false))
    style.addImage(IMG_OSM_SELECTED, createOsmPinBitmap(density, isSelected = true))
    style.addImage(IMG_OSM_NORMAL, createOsmPinBitmap(density, isSelected = false))
  }

  val styleFontStack: Array<String>? =
    style.layers
      .filterIsInstance<SymbolLayer>()
      .filter { it.id != LAYER_TURFS && it.id != LAYER_TURFS_LABELS && it.id != LAYER_OSM_PITCHES }
      .firstNotNullOfOrNull { existing ->
        runCatching { existing.textFont.value?.takeIf { it.isNotEmpty() } }.getOrNull()
      }

  // Install route polyline layers BEFORE turf/OSM pins so routes always draw underneath pins and the blue dot
  if (style.getSource(SOURCE_ROUTE_TRAVELLED) == null) {
    style.addSource(GeoJsonSource(SOURCE_ROUTE_TRAVELLED))
    val travelledLayer =
      LineLayer(LAYER_ROUTE_TRAVELLED, SOURCE_ROUTE_TRAVELLED).withProperties(
        lineColor(AndroidColor.parseColor("#60A5FA")),
        lineOpacity(0.32f),
        lineWidth(6.5f),
        lineCap(Property.LINE_CAP_ROUND),
        lineJoin(Property.LINE_JOIN_ROUND),
      )
    if (style.getLayer(LAYER_OSM_PITCHES) != null) {
      style.addLayerBelow(travelledLayer, LAYER_OSM_PITCHES)
    } else if (style.getLayer(LAYER_TURFS) != null) {
      style.addLayerBelow(travelledLayer, LAYER_TURFS)
    } else {
      style.addLayer(travelledLayer)
    }
  }
  if (style.getSource(SOURCE_ROUTE_REMAINING) == null) {
    style.addSource(GeoJsonSource(SOURCE_ROUTE_REMAINING))
    val remainingLayer =
      LineLayer(LAYER_ROUTE_REMAINING, SOURCE_ROUTE_REMAINING).withProperties(
        lineColor(AndroidColor.parseColor("#2563EB")),
        lineOpacity(0.95f),
        lineWidth(7.0f),
        lineCap(Property.LINE_CAP_ROUND),
        lineJoin(Property.LINE_JOIN_ROUND),
      )
    if (style.getLayer(LAYER_OSM_PITCHES) != null) {
      style.addLayerBelow(remainingLayer, LAYER_OSM_PITCHES)
    } else if (style.getLayer(LAYER_TURFS) != null) {
      style.addLayerBelow(remainingLayer, LAYER_TURFS)
    } else {
      style.addLayer(remainingLayer)
    }
  }
  if (style.getSource(SOURCE_ROUTE_FALLBACK) == null) {
    style.addSource(GeoJsonSource(SOURCE_ROUTE_FALLBACK))
    val fallbackLayer =
      LineLayer(LAYER_ROUTE_FALLBACK, SOURCE_ROUTE_FALLBACK).withProperties(
        lineColor(AndroidColor.parseColor("#2563EB")),
        lineOpacity(0.85f),
        lineWidth(5.5f),
        lineDasharray(arrayOf(2.5f, 2.0f)),
        lineJoin(Property.LINE_JOIN_ROUND),
      )
    if (style.getLayer(LAYER_OSM_PITCHES) != null) {
      style.addLayerBelow(fallbackLayer, LAYER_OSM_PITCHES)
    } else if (style.getLayer(LAYER_TURFS) != null) {
      style.addLayerBelow(fallbackLayer, LAYER_TURFS)
    } else {
      style.addLayer(fallbackLayer)
    }
  }

  if (MapTileConfig.ENABLE_OSM_PITCHES && style.getSource(SOURCE_OSM_PITCHES) == null) {
    style.addSource(GeoJsonSource(SOURCE_OSM_PITCHES))
    val osmLayer =
      SymbolLayer(LAYER_OSM_PITCHES, SOURCE_OSM_PITCHES).withProperties(
        iconImage(get("icon")),
        iconAllowOverlap(true),
        iconIgnorePlacement(true),
        textField(get("label")),
        textSize(10f),
        textColor(AndroidColor.parseColor("#A7F3D0")),
        textHaloColor(AndroidColor.parseColor("#0A0A0E")),
        textHaloWidth(1.2f),
        textOffset(arrayOf(0f, 1.9f)),
        textOptional(true),
        textAllowOverlap(false),
      )
    if (styleFontStack != null) {
      osmLayer.setProperties(textFont(styleFontStack))
    }
    style.addLayer(osmLayer)
  }

  if (style.getSource(SOURCE_TURFS) == null) {
    style.addSource(GeoJsonSource(SOURCE_TURFS))
    style.addLayer(
      SymbolLayer(LAYER_TURFS, SOURCE_TURFS).withProperties(
        iconImage(get("icon")),
        iconAllowOverlap(true),
        iconIgnorePlacement(true),
      )
    )
    val labelLayer =
      SymbolLayer(LAYER_TURFS_LABELS, SOURCE_TURFS).withProperties(
        textField(get("label")),
        textSize(11.5f),
        textColor(AndroidColor.WHITE),
        textHaloColor(AndroidColor.parseColor("#0A0A0E")),
        textHaloWidth(1.6f),
        textAnchor(Property.TEXT_ANCHOR_TOP),
        textOffset(arrayOf(0f, 1.35f)),
        textOptional(true),
        textAllowOverlap(true),
        textIgnorePlacement(true),
      )
    if (styleFontStack != null) {
      labelLayer.setProperties(textFont(styleFontStack))
    }
    // Always show turf names at normal zoom levels; hide only when zoomed far out (whole country)
    labelLayer.minZoom = MapTileConfig.TURF_NAME_LABEL_MIN_ZOOM
    style.addLayer(labelLayer)
  }
}

private fun updateRouteLayers(
  style: Style,
  routeOverlay: MapRouteOverlay,
) {
  fun lineCollection(points: List<GeoPoint>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val lngLats = points.map { Point.fromLngLat(it.longitude, it.latitude) }
    val feature = Feature.fromGeometry(LineString.fromLngLats(lngLats))
    return FeatureCollection.fromFeatures(listOf(feature))
  }

  val travelledList =
    if (routeOverlay.isStraightLineFallback) emptyList() else routeOverlay.travelledPoints
  val remainingList =
    if (routeOverlay.isStraightLineFallback) emptyList() else routeOverlay.remainingPoints
  val fallbackList =
    if (routeOverlay.isStraightLineFallback) routeOverlay.remainingPoints else emptyList()

  style.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_TRAVELLED)?.setGeoJson(lineCollection(travelledList))
  style.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_REMAINING)?.setGeoJson(lineCollection(remainingList))
  style.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_FALLBACK)?.setGeoJson(lineCollection(fallbackList))
}

private fun updateGeoJsonLayers(
  style: Style,
  turfs: List<TurfListing>,
  osmPitches: List<OsmPitch>,
  selectedTurfId: String?,
  selectedOsmPitchId: String?,
) {
  val turfFeatures =
    turfs
      .filter { it.hasValidCoordinates() }
      .map { turf ->
        val isSelected = selectedOsmPitchId == null && turf.id == selectedTurfId
        Feature.fromGeometry(Point.fromLngLat(turf.longitude, turf.latitude)).apply {
          addStringProperty("id", turf.id)
          addStringProperty("label", formatMapTurfLabel(turf.name, maxChars = 18))
          addStringProperty("icon", if (isSelected) IMG_TURF_SELECTED else IMG_TURF_NORMAL)
        }
      }
  style.getSourceAs<GeoJsonSource>(SOURCE_TURFS)?.setGeoJson(
    FeatureCollection.fromFeatures(turfFeatures)
  )

  if (MapTileConfig.ENABLE_OSM_PITCHES) {
    val osmFeatures =
      osmPitches.map { pitch ->
        val isSelected = pitch.id == selectedOsmPitchId
        Feature.fromGeometry(Point.fromLngLat(pitch.longitude, pitch.latitude)).apply {
          addStringProperty("id", pitch.id)
          addStringProperty("label", if (isSelected) pitch.name else "")
          addStringProperty("icon", if (isSelected) IMG_OSM_SELECTED else IMG_OSM_NORMAL)
        }
      }
    style.getSourceAs<GeoJsonSource>(SOURCE_OSM_PITCHES)?.setGeoJson(
      FeatureCollection.fromFeatures(osmFeatures)
    )
  } else {
    style.getSourceAs<GeoJsonSource>(SOURCE_OSM_PITCHES)?.setGeoJson(
      FeatureCollection.fromFeatures(emptyList())
    )
  }
}

private fun createSoccerBallPinBitmap(
  density: Float,
  isSelected: Boolean,
): Bitmap {
  val sizeDp = if (isSelected) 54f else 38f
  val sizePx = (sizeDp * density).toInt().coerceAtLeast(36)
  val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap)
  val cx = sizePx / 2f
  val cy = sizePx / 2f
  val crimson = AndroidColor.parseColor("#E61E2A")

  if (isSelected) {
    val haloPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader =
          RadialGradient(
            cx,
            cy,
            cx,
            intArrayOf(
              AndroidColor.argb(150, AndroidColor.red(crimson), AndroidColor.green(crimson), AndroidColor.blue(crimson)),
              AndroidColor.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
          )
      }
    canvas.drawCircle(cx, cy, cx, haloPaint)
  }

  val badgeRadius = if (isSelected) cx * 0.70f else cx * 0.84f
  val badgeBgPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = if (isSelected) crimson else AndroidColor.parseColor("#181A22")
    }
  canvas.drawCircle(cx, cy, badgeRadius, badgeBgPaint)

  val badgeBorderPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = (if (isSelected) 2.5f else 1.8f) * density
      color = if (isSelected) AndroidColor.WHITE else crimson
    }
  canvas.drawCircle(cx, cy, badgeRadius, badgeBorderPaint)

  // White football / soccer ball sphere
  val ballRadius = badgeRadius * 0.62f
  val ballFillPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = AndroidColor.WHITE
    }
  canvas.drawCircle(cx, cy, ballRadius, ballFillPaint)

  val ballOutlinePaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.2f * density
      color = AndroidColor.parseColor("#111318")
    }
  canvas.drawCircle(cx, cy, ballRadius, ballOutlinePaint)

  // Center pentagon + seam spokes
  val patchPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = AndroidColor.parseColor("#111318")
    }
  val seamPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.15f * density
      color = AndroidColor.parseColor("#111318")
    }

  val pentR = ballRadius * 0.36f
  val pentagon = Path()
  for (i in 0 until 5) {
    val angle = -PI / 2.0 + i * (2.0 * PI / 5.0)
    val px = cx + (pentR * cos(angle)).toFloat()
    val py = cy + (pentR * sin(angle)).toFloat()
    if (i == 0) pentagon.moveTo(px, py) else pentagon.lineTo(px, py)
    val ox = cx + (ballRadius * 0.92f * cos(angle)).toFloat()
    val oy = cy + (ballRadius * 0.92f * sin(angle)).toFloat()
    canvas.drawLine(px, py, ox, oy, seamPaint)
  }
  pentagon.close()
  canvas.drawPath(pentagon, patchPaint)

  return bitmap
}

private fun createOsmPinBitmap(
  density: Float,
  isSelected: Boolean,
): Bitmap {
  val sizeDp = if (isSelected) 42f else 28f
  val sizePx = (sizeDp * density).toInt().coerceAtLeast(30)
  val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bitmap)
  val cx = sizePx / 2f
  val cy = sizePx / 2f
  val emerald = AndroidColor.parseColor("#22C55E")

  if (isSelected) {
    val haloPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader =
          RadialGradient(
            cx,
            cy,
            cx,
            intArrayOf(
              AndroidColor.argb(140, AndroidColor.red(emerald), AndroidColor.green(emerald), AndroidColor.blue(emerald)),
              AndroidColor.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
          )
      }
    canvas.drawCircle(cx, cy, cx, haloPaint)
  }

  val bodyRadius = if (isSelected) cx * 0.68f else cx * 0.80f
  val bodyPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = if (isSelected) AndroidColor.parseColor("#16A34A") else AndroidColor.parseColor("#121B17")
    }
  canvas.drawCircle(cx, cy, bodyRadius, bodyPaint)

  val borderPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = (if (isSelected) 2.2f else 1.6f) * density
      color = if (isSelected) AndroidColor.WHITE else emerald
    }
  canvas.drawCircle(cx, cy, bodyRadius, borderPaint)

  val innerPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = AndroidColor.parseColor("#DCFCE7")
    }
  canvas.drawCircle(cx, cy, bodyRadius * 0.34f, innerPaint)

  return bitmap
}
