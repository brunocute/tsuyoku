package com.tsuyoku.run

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.tsuyoku.ui.components.SecondaryButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tsuyoku.ui.theme.TsuyokuColors
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

/** OpenFreeMap: free vector tiles, no API key. Its Liberty style includes a 3D building layer. */
const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
const val MAP_ATTRIBUTION = "© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors"

private const val ROUTE_SOURCE = "tsuyoku-route"
private const val ME_SOURCE = "tsuyoku-me"
private const val FOLLOW_ZOOM = 16.5
private const val FOLLOW_TILT = 60.0

/**
 * Tilted 3D map (MapLibre Native) with the live route line and the current position.
 * Follows your location until you pan the map; "Re-center" turns following back on.
 * Attribution is always shown as text at the bottom, plus MapLibre's own (i) button.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun RunMap(snapshot: RunSnapshot, locationGranted: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(null)
            // Let the map, not the surrounding scrolling list, own drags that start on it.
            setOnTouchListener { v, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var follow by remember { mutableStateOf(true) }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isLogoEnabled = true
            m.uiSettings.isCompassEnabled = true
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) follow = false
            }
            m.cameraPosition = initialCamera(context)
            m.setStyle(Style.Builder().fromUri(MAP_STYLE_URL)) { s ->
                s.addSource(GeoJsonSource(ROUTE_SOURCE))
                s.addSource(GeoJsonSource(ME_SOURCE))
                s.addLayer(
                    LineLayer("tsuyoku-route-line", ROUTE_SOURCE).withProperties(
                        PropertyFactory.lineColor(TsuyokuColors.Route.toArgb()),
                        PropertyFactory.lineWidth(6f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    )
                )
                s.addLayer(
                    CircleLayer("tsuyoku-me-dot", ME_SOURCE).withProperties(
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleColor(TsuyokuColors.Ink.toArgb()),
                        PropertyFactory.circleStrokeColor(Color.White.toArgb()),
                        PropertyFactory.circleStrokeWidth(3f),
                    )
                )
                style = s
            }
        }
    }

    // Permission granted after the map opened: jump to the last known position instead of the world view.
    LaunchedEffect(map, locationGranted) {
        val m = map ?: return@LaunchedEffect
        if (locationGranted && follow && snapshot.lastFix == null) m.cameraPosition = initialCamera(context)
    }

    LaunchedEffect(style, snapshot.segments, snapshot.lastFix) {
        val s = style ?: return@LaunchedEffect
        val lines = snapshot.segments.filter { it.size >= 2 }.map { seg -> seg.map { Point.fromLngLat(it.lon, it.lat) } }
        s.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(
            if (lines.isEmpty()) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(MultiLineString.fromLngLats(lines)))
        )
        val me = snapshot.lastFix
        s.getSourceAs<GeoJsonSource>(ME_SOURCE)?.setGeoJson(
            if (me == null) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(me.lon, me.lat)))
        )
        if (follow && me != null) map?.animateCamera(CameraUpdateFactory.newCameraPosition(followCamera(snapshot, me)), 800)
    }

    Box(modifier.clip(com.tsuyoku.ui.components.Corners.Card)) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        Text(
            MAP_ATTRIBUTION,
            fontSize = 10.sp,
            color = Color.Black,
            // Top-left so it never covers MapLibre's own logo and (i) attribution button.
            modifier = Modifier.align(Alignment.TopStart)
                .padding(start = 4.dp, top = 4.dp, end = 56.dp)
                .background(Color.White.copy(alpha = 0.75f))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
        if (!follow) {
            SecondaryButton(
                "Re-center",
                onClick = {
                    follow = true
                    snapshot.lastFix?.let { map?.animateCamera(CameraUpdateFactory.newCameraPosition(followCamera(snapshot, it)), 800) }
                },
                container = TsuyokuColors.Ink,
                height = 44.dp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
            )
        }
    }
}

/** Heading along the most recent movement so the tilted view looks ahead. */
private fun followCamera(snapshot: RunSnapshot, me: RunPoint): CameraPosition {
    val recent = snapshot.segments.lastOrNull { it.size >= 2 }?.takeLast(2)
    val builder = CameraPosition.Builder().target(LatLng(me.lat, me.lon)).zoom(FOLLOW_ZOOM).tilt(FOLLOW_TILT)
    if (recent != null) builder.bearing(RunMath.bearingDeg(recent[0].lat, recent[0].lon, recent[1].lat, recent[1].lon))
    return builder.build()
}

private fun initialCamera(context: Context): CameraPosition {
    val last = lastKnownLocation(context)
    return if (last != null) {
        CameraPosition.Builder().target(LatLng(last.first, last.second)).zoom(FOLLOW_ZOOM).tilt(FOLLOW_TILT).build()
    } else {
        CameraPosition.Builder().target(LatLng(20.0, 0.0)).zoom(1.0).build()
    }
}

private fun lastKnownLocation(context: Context): Pair<Double, Double>? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return try {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.let { it.latitude to it.longitude }
    } catch (_: SecurityException) {
        null
    }
}
