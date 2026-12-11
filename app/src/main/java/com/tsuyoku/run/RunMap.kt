package com.tsuyoku.run

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tsuyoku.ui.theme.TsuyokuColors
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.cos
import kotlin.math.sin

/** OpenFreeMap: free vector tiles, no API key. Its Liberty style includes a 3D building layer. */
const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
const val MAP_ATTRIBUTION = "© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors"

private const val ROUTE_SOURCE = "tsuyoku-route"
private const val GAP_SOURCE = "tsuyoku-gaps"
private const val ME_SOURCE = "tsuyoku-me"
private const val ACCURACY_SOURCE = "tsuyoku-accuracy"
private const val GHOST_ROUTE_SOURCE = "tsuyoku-ghost-route"
private const val GHOST_SOURCE = "tsuyoku-ghost"
private const val FOLLOW_ZOOM = 16.5
private const val FOLLOW_TILT = 55.0

/** How the camera moves: follow you facing your direction, follow you with north up, or stay where you panned. */
enum class CameraMode { FOLLOW, NORTH_UP, FREE }

/**
 * Full-screen MapLibre map with the route, your position (dot plus accuracy circle) and a camera
 * that glides after you. Panning switches to [CameraMode.FREE] via [onPanned]. With [fitRoute],
 * it frames a whole saved route instead.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun RunMap(
    segments: List<List<RunPoint>>,
    position: RunPoint?,
    accuracyM: Float?,
    headingDeg: Double?,
    mode: CameraMode,
    onPanned: () -> Unit,
    modifier: Modifier = Modifier,
    fitRoute: Boolean = false,
    bottomPaddingPx: Int = 0,
    recenterTick: Int = 0,
    /** Item 11: the raced activity's route (faint) and where its ghost is now. */
    ghostRoute: List<List<RunPoint>> = emptyList(),
    ghostPosition: RunPoint? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val panned by rememberUpdatedState(onPanned)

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
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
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
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) panned()
            }
            m.cameraPosition = position?.let { CameraPosition.Builder().target(LatLng(it.lat, it.lon)).zoom(FOLLOW_ZOOM).build() }
                ?: CameraPosition.Builder().target(LatLng(20.0, 0.0)).zoom(1.0).build()
            m.setStyle(Style.Builder().fromUri(MAP_STYLE_URL)) { s ->
                s.addSource(GeoJsonSource(GHOST_ROUTE_SOURCE))
                s.addSource(GeoJsonSource(ROUTE_SOURCE))
                s.addSource(GeoJsonSource(GAP_SOURCE))
                s.addSource(GeoJsonSource(GHOST_SOURCE))
                // Under your own line: the ghost's route, faint and dashed.
                s.addLayer(
                    LineLayer("tsuyoku-ghost-line", GHOST_ROUTE_SOURCE).withProperties(
                        PropertyFactory.lineColor(TsuyokuColors.White.toArgb()),
                        PropertyFactory.lineOpacity(0.45f),
                        PropertyFactory.lineWidth(4f),
                        PropertyFactory.lineDasharray(arrayOf(1.5f, 1.5f)),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    )
                )
                s.addSource(GeoJsonSource(ACCURACY_SOURCE))
                s.addSource(GeoJsonSource(ME_SOURCE))
                s.addLayer(
                    LineLayer("tsuyoku-route-line", ROUTE_SOURCE).withProperties(
                        PropertyFactory.lineColor(TsuyokuColors.Lime.toArgb()),
                        PropertyFactory.lineWidth(6f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    )
                )
                // Signal gaps: an estimate, so dashed.
                s.addLayer(
                    LineLayer("tsuyoku-gap-line", GAP_SOURCE).withProperties(
                        PropertyFactory.lineColor(TsuyokuColors.Lime.toArgb()),
                        PropertyFactory.lineWidth(4f),
                        PropertyFactory.lineDasharray(arrayOf(1f, 2f)),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    )
                )
                s.addLayer(
                    FillLayer("tsuyoku-accuracy-fill", ACCURACY_SOURCE).withProperties(
                        PropertyFactory.fillColor(TsuyokuColors.Lime.toArgb()),
                        PropertyFactory.fillOpacity(0.15f),
                        PropertyFactory.fillOutlineColor(TsuyokuColors.Lime.toArgb()),
                    )
                )
                s.addLayer(
                    CircleLayer("tsuyoku-ghost-dot", GHOST_SOURCE).withProperties(
                        PropertyFactory.circleRadius(7f),
                        PropertyFactory.circleColor(TsuyokuColors.White.toArgb()),
                        PropertyFactory.circleOpacity(0.7f),
                        PropertyFactory.circleStrokeColor(TsuyokuColors.Ink.toArgb()),
                        PropertyFactory.circleStrokeWidth(2f),
                        PropertyFactory.circleStrokeOpacity(0.7f),
                    )
                )
                s.addLayer(
                    CircleLayer("tsuyoku-me-dot", ME_SOURCE).withProperties(
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleColor(TsuyokuColors.Lime.toArgb()),
                        PropertyFactory.circleStrokeColor(TsuyokuColors.Ink.toArgb()),
                        PropertyFactory.circleStrokeWidth(3f),
                    )
                )
                style = s
            }
        }
    }

    LaunchedEffect(map, bottomPaddingPx) { map?.setPadding(0, 0, 0, bottomPaddingPx) }

    // Route, dot and accuracy circle.
    LaunchedEffect(style, segments, position, accuracyM) {
        val s = style ?: return@LaunchedEffect
        for ((source, route) in listOf(ROUTE_SOURCE to solidLines(segments), GAP_SOURCE to estimatedLines(segments))) {
            val lines = route.filter { it.size >= 2 }.map { seg -> seg.map { Point.fromLngLat(it.lon, it.lat) } }
            s.getSourceAs<GeoJsonSource>(source)?.setGeoJson(
                if (lines.isEmpty()) FeatureCollection.fromFeatures(emptyList())
                else FeatureCollection.fromFeature(Feature.fromGeometry(MultiLineString.fromLngLats(lines)))
            )
        }
        s.getSourceAs<GeoJsonSource>(ME_SOURCE)?.setGeoJson(
            if (position == null || fitRoute) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(position.lon, position.lat)))
        )
        s.getSourceAs<GeoJsonSource>(ACCURACY_SOURCE)?.setGeoJson(
            if (position == null || accuracyM == null || fitRoute || accuracyM > 500f) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(circle(position, accuracyM.toDouble())))
        )
    }

    LaunchedEffect(style, ghostRoute) {
        val s = style ?: return@LaunchedEffect
        val lines = ghostRoute.filter { it.size >= 2 }.map { seg -> seg.map { Point.fromLngLat(it.lon, it.lat) } }
        s.getSourceAs<GeoJsonSource>(GHOST_ROUTE_SOURCE)?.setGeoJson(
            if (lines.isEmpty()) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(MultiLineString.fromLngLats(lines)))
        )
    }
    LaunchedEffect(style, ghostPosition) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(GHOST_SOURCE)?.setGeoJson(
            if (ghostPosition == null) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(ghostPosition.lon, ghostPosition.lat)))
        )
    }

    // Camera: frame a saved route, or glide after the newest position.
    LaunchedEffect(map, fitRoute, segments.firstOrNull()?.firstOrNull()) {
        val m = map ?: return@LaunchedEffect
        if (!fitRoute) return@LaunchedEffect
        val pts = segments.flatten()
        if (pts.size >= 2) {
            val b = LatLngBounds.Builder().apply { pts.forEach { include(LatLng(it.lat, it.lon)) } }.build()
            m.animateCamera(CameraUpdateFactory.newLatLngBounds(b, 80), 700)
        } else pts.firstOrNull()?.let { m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lon), FOLLOW_ZOOM), 700) }
    }
    LaunchedEffect(map, position, headingDeg, mode, fitRoute, recenterTick) {
        val m = map ?: return@LaunchedEffect
        val p = position ?: return@LaunchedEffect
        if (fitRoute || mode == CameraMode.FREE) return@LaunchedEffect
        val cam = CameraPosition.Builder().target(LatLng(p.lat, p.lon)).zoom(maxOf(m.cameraPosition.zoom, 15.0).let { if (it < 15.5) FOLLOW_ZOOM else it })
        if (mode == CameraMode.FOLLOW) cam.tilt(FOLLOW_TILT).bearing(headingDeg ?: m.cameraPosition.bearing)
        else cam.tilt(0.0).bearing(0.0)
        m.animateCamera(CameraUpdateFactory.newCameraPosition(cam.build()), 900)
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        Text(
            MAP_ATTRIBUTION,
            fontSize = 10.sp,
            color = Color.Black,
            modifier = Modifier.align(Alignment.BottomStart)
                .padding(start = 4.dp, bottom = 4.dp, end = 56.dp)
                .background(Color.White.copy(alpha = 0.75f))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

/** A 48-sided polygon of [radiusM] around [c], for the accuracy circle. */
private fun circle(c: RunPoint, radiusM: Double): Polygon {
    val mPerDegLat = 111_195.0
    val mPerDegLon = mPerDegLat * cos(Math.toRadians(c.lat))
    val ring = (0..48).map { i ->
        val a = 2 * Math.PI * i / 48
        Point.fromLngLat(c.lon + radiusM * sin(a) / mPerDegLon, c.lat + radiusM * cos(a) / mPerDegLat)
    }
    return Polygon.fromLngLats(listOf(ring))
}
