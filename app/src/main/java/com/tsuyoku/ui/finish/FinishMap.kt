package com.tsuyoku.ui.finish

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** OpenFreeMap's dark style: real streets and outlines, dim enough for the glowing route on top. */
const val FINISH_MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/dark"

/**
 * A still, dark map behind the finish animation. The camera centres and zooms on the route so
 * it fills [box] (pixels, in this view's coordinates), then [onPlaced] gets every route point's
 * position on screen so the drawn route sits exactly on the streets. Offline, the map stays
 * black and the route draws as before.
 */
@Composable
internal fun FinishMap(shape: RouteShape, box: Rect?, onPlaced: (List<Offset>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        // Texture mode so the overlay's fade applies to the map too.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val placed by rememberUpdatedState(onPlaced)

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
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
            m.uiSettings.setAllGesturesEnabled(false)
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.uiSettings.isAttributionEnabled = false
            m.setStyle(Style.Builder().fromUri(FINISH_MAP_STYLE_URL))
            map = m
        }
    }

    // Centre and zoom on the route, then hand back where each point landed.
    LaunchedEffect(map, box, shape) {
        val m = map ?: return@LaunchedEffect
        val b = box ?: return@LaunchedEffect
        if (!shape.drawable || mapView.width == 0) return@LaunchedEffect
        val bounds = LatLngBounds.Builder().apply { shape.lats.indices.forEach { include(LatLng(shape.lats[it], shape.lons[it])) } }.build()
        m.moveCamera(
            CameraUpdateFactory.newLatLngBounds(
                bounds,
                b.left.toInt(), b.top.toInt(),
                (mapView.width - b.right).toInt().coerceAtLeast(0), (mapView.height - b.bottom).toInt().coerceAtLeast(0),
            )
        )
        val proj = m.projection
        placed(shape.lats.indices.map { i -> proj.toScreenLocation(LatLng(shape.lats[i], shape.lons[i])).let { Offset(it.x, it.y) } })
    }

    AndroidView(factory = { mapView }, modifier = modifier.fillMaxSize())
}
