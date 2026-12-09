package com.avalemon.spotcheck.ui.explore

import androidx.compose.ui.res.painterResource
import com.avalemon.spotcheck.R
import android.location.Location
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import com.google.maps.android.compose.ComposeMapColorScheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.avalemon.spotcheck.data.Building
import com.avalemon.spotcheck.data.Catalog
import com.avalemon.spotcheck.data.ExploreView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MapProperties
import com.google.android.gms.maps.GoogleMapOptions
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.launch

/** Roughly the middle of Central Grounds; the map opens here until we have a nearby fix. */
private val GroundsCenter = LatLng(38.0345, -78.5075)
private const val GROUNDS_ZOOM = 15f

/** Only jump to the user's position when they're actually near Grounds (emulators default to California). */
private const val NEARBY_METERS = 3_000f

/** Buildings with coordinates and at least one facility in [category], paired with that count. */
private fun buildingPins(catalog: Catalog, category: String?): List<Pair<Building, Int>> =
    catalog.buildings.values
        .filter { it.latitude != null && it.longitude != null }
        .map { b -> b to catalog.facilities.count { it.buildingId == b.id && (category == null || it.category == category) } }
        .filter { (_, count) -> count > 0 }

/** The user's position when they're on or near Grounds; otherwise Central Grounds. */
private fun mapCenter(userLocation: LatLng?): LatLng {
    val here = userLocation ?: return GroundsCenter
    val meters = FloatArray(1).also {
        Location.distanceBetween(here.latitude, here.longitude, GroundsCenter.latitude, GroundsCenter.longitude, it)
    }[0]
    return if (meters < NEARBY_METERS) here else GroundsCenter
}

private data class PinColors(val normal: Color, val onNormal: Color, val selected: Color, val onSelected: Color)

/** Circular badge showing the building's facility count; the selected building's is larger and tertiary. */
@Composable
@GoogleMapComposable
private fun BuildingMarker(
    building: Building,
    count: Int,
    selected: Boolean,
    colors: PinColors,
    onClick: () -> Unit,
) {
    val fill = if (selected) colors.selected else colors.normal
    val onFill = if (selected) colors.onSelected else colors.onNormal
    val size = if (selected) 40.dp else 32.dp
    MarkerComposable(
        building.id, selected, count, fill, size,
        state = rememberUpdatedMarkerState(LatLng(building.latitude!!, building.longitude!!)),
        title = building.name,
        contentDescription = "${building.name}, ${facilityCount(count)}",
        anchor = Offset(0.5f, 0.5f),
        zIndex = if (selected) 1f else 0f,
        onClick = { onClick(); true }, // true suppresses the default info window.
    ) {
        // Elevation shadows don't render (MarkerComposable draws into a software bitmap), so the
        // shadow is a translucent black circle offset downward; the padding keeps it from being clipped.
        Box(Modifier.padding(3.dp)) {
            Box(Modifier.offset(y = 1.5.dp).size(size).background(Color.Black.copy(alpha = 0.25f), CircleShape))
            Box(
                Modifier.size(size)
                    .background(fill, CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(count.toString(), color = onFill, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * The one interactive map of Grounds behind Explore's bottom sheet: one pin per building with
 * facilities in the active category. [bottomInset] is the part covered by the sheet, so the
 * camera center, Google logo and recenter button stay in the visible area. In list mode the
 * sheet covers the whole map.
 */
@Composable
fun ExploreMap(vm: ExploreViewModel, bottomInset: Dp) {
    val catalog = vm.catalog
    val scope = rememberCoroutineScope()
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(GroundsCenter, GROUNDS_ZOOM)
    }
    val mapMode = vm.view == ExploreView.MAP

    // Center on the user once per Explore session, and only if they're on or near Grounds.
    var centeredOnUser by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.userLocation) {
        val here = vm.userLocation ?: return@LaunchedEffect
        if (!centeredOnUser && mapCenter(here) == here) {
            centeredOnUser = true
            camera.animate(CameraUpdateFactory.newLatLngZoom(here, 16f))
        }
    }

    // Keep the selected building centered in the visible map. Changing contentPadding doesn't move
    // the camera, so re-aim whenever the selection or the sheet-covered inset changes. While the
    // sheet is dragged this restarts every frame, so the short animation follows the sheet.
    val selected = vm.buildingId?.let { catalog?.buildings?.get(it) }
    LaunchedEffect(selected, bottomInset) {
        val lat = selected?.latitude ?: return@LaunchedEffect
        val lng = selected.longitude ?: return@LaunchedEffect
        camera.animate(CameraUpdateFactory.newLatLng(LatLng(lat, lng)), durationMs = 300)
    }

    val pins = remember(catalog, vm.category) { catalog?.let { buildingPins(it, vm.category) }.orEmpty() }
    val colors = MaterialTheme.colorScheme.let { PinColors(it.primary, it.onPrimary, it.tertiary, it.onTertiary) }
    BackHandler(enabled = mapMode && vm.buildingId != null) { vm.onBuilding(null) }

    // Creating the native MapView blocks the UI thread for a few hundred ms. Returning to Explore with
    // a predictive back gesture composes this screen mid-gesture, so wait until the screen's enter
    // transition has settled before adding the map; a plain surface shows in its place until then.
    val transition = LocalNavAnimatedContentScope.current.transition
    var mapReady by remember { mutableStateOf(false) }
    val settled = transition.currentState == transition.targetState
    LaunchedEffect(settled) { if (settled) mapReady = true }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        if (mapReady) GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            // Start the native map at the saved camera, so it doesn't flash the default world view first.
            googleMapOptionsFactory = { GoogleMapOptions().camera(camera.position) },
            contentDescription = "Map of Grounds with building pins",
            properties = MapProperties(isMyLocationEnabled = vm.hasLocationPermission),
            // Follow the app's Light/Dark setting, not the system's.
            mapColorScheme = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) ComposeMapColorScheme.DARK else ComposeMapColorScheme.LIGHT,
            uiSettings = MapUiSettings(
                myLocationButtonEnabled = false, // Replaced by the themed button below.
                zoomControlsEnabled = false,
                mapToolbarEnabled = false,
                indoorLevelPickerEnabled = false,
            ),
            contentPadding = PaddingValues(bottom = bottomInset),
            onMapClick = { vm.onBuilding(null) }, // The map is hidden in list mode, so this is map mode.
        ) {
            pins.forEach { (b, count) ->
                key(b.id) {
                    BuildingMarker(b, count, selected = b.id == vm.buildingId, colors = colors) {
                        vm.onBuilding(b.id)
                        vm.onView(ExploreView.MAP)
                    }
                }
            }
        }
        if (vm.hasLocationPermission && vm.userLocation != null && mapMode) {
            SmallFloatingActionButton(
                onClick = { scope.launch { camera.animate(CameraUpdateFactory.newLatLngZoom(vm.userLocation!!, 16f)) } },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            ) {
                Icon(painterResource(R.drawable.ic_my_location), contentDescription = "Center on my location")
            }
        }
    }
}

internal fun facilityCount(n: Int) = if (n == 1) "1 facility" else "$n facilities"
