package com.hades.safepath.ui.map.offline

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.location.Location
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.hades.safepath.R
import com.hades.safepath.databinding.FragmentOfflineMapBinding
import com.hades.safepath.location.LastLocationCache
import com.hades.safepath.map.offline.OfflineMapLayerRepository
import com.hades.safepath.map.offline.OfflineTileRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import javax.inject.Inject

/**
 * Fully offline-capable evacuation map:
 * OsmDroid + optional local MBTiles/ZIP, GeoJSON hazard/road overlays,
 * Room shelters, Dijkstra route polyline, FusedLocation + LastLocationCache.
 *
 * Airplane Mode / no cellular: never crashes; falls back to last-known GPS
 * or Ratnapura pilot coordinates via [LastLocationCache].
 */
@AndroidEntryPoint
class OfflineMapFragment : Fragment() {

    private var _binding: FragmentOfflineMapBinding? = null
    private val binding get() = _binding!!

    private val viewModel: OfflineMapViewModel by viewModels()

    @Inject lateinit var lastLocationCache: LastLocationCache

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var myLocationOverlay: MyLocationNewOverlay? = null
    private var routePolyline: Polyline? = null
    private val shelterMarkers = mutableListOf<Marker>()
    private val layerOverlays = mutableListOf<org.osmdroid.views.overlay.Overlay>()
    private var locationUpdatesActive = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            onFreshLocation(loc)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            enableMyLocationOverlay()
            startLocationUpdates()
        } else {
            applyCachedOrFallbackLocation()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val prefs = requireContext().getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
        Configuration.getInstance().load(requireContext(), prefs)
        Configuration.getInstance().userAgentValue = requireContext().packageName
        _binding = FragmentOfflineMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        setupMapChrome()
        observeViewModel()
        viewModel.initializeOfflineMap()
        requestUserLocation()

        binding.btnMapBack.setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
        binding.btnEvacuate.setOnClickListener {
            viewModel.calculateEvacuationRoute()
        }
        binding.btnRouteHere.setOnClickListener {
            viewModel.selectedShelter.value?.shelter?.let { viewModel.routeToShelter(it) }
        }
        binding.cardShelterDetail.setOnLongClickListener {
            viewModel.clearShelterSelection()
            true
        }
    }

    private fun setupMapChrome() {
        binding.mapView.setMultiTouchControls(true)
        binding.mapView.zoomController.setVisibility(
            CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT
        )
        binding.mapView.minZoomLevel = OfflineTileRepository.ZOOM_MIN.toDouble()
        binding.mapView.maxZoomLevel = OfflineTileRepository.ZOOM_MAX.toDouble()
        binding.mapView.controller.setZoom(11.0)
        binding.mapView.controller.setCenter(SRI_LANKA_CENTER)
        // Dark canvas so overlays remain readable without basemap tiles
        binding.mapView.setBackgroundColor(Color.parseColor("#0B1220"))
        // Hard offline: never open HTTP for tiles
        binding.mapView.setUseDataConnection(false)
    }

    private fun observeViewModel() {
        viewModel.status.observe(viewLifecycleOwner) { binding.tvMapStatus.text = it }

        viewModel.tileSetup.observe(viewLifecycleOwner) { setup ->
            setup ?: return@observe
            applyTileSetup(setup)
        }

        viewModel.overlays.observe(viewLifecycleOwner) { pack ->
            pack ?: return@observe
            drawStaticLayers(pack)
        }

        viewModel.shelters.observe(viewLifecycleOwner) { items ->
            drawShelters(items)
        }

        viewModel.route.observe(viewLifecycleOwner) { nodes ->
            drawRoute(nodes.map { GeoPoint(it.lat, it.lon) })
        }

        viewModel.selectedShelter.observe(viewLifecycleOwner) { item ->
            if (item == null) {
                binding.cardShelterDetail.isVisible = false
                return@observe
            }
            binding.cardShelterDetail.isVisible = true
            binding.tvShelterName.text = item.shelter.name
            val dist = item.distanceMeters?.let { d ->
                if (d >= 1000) String.format("%.1f km away", d / 1000.0)
                else String.format("%.0f m away", d)
            } ?: "Distance unknown"
            binding.tvShelterMeta.text = "${item.shelter.district} · $dist"
            val verified = if (item.shelter.isVerified) "Verified" else "Unverified"
            binding.tvShelterCapacity.text =
                "Capacity: ${item.shelter.capacityPersons} persons · $verified"
            binding.tvShelterContact.text = if (item.shelter.contactPhone.isNotBlank()) {
                "Contact: ${item.shelter.contactPhone}"
            } else {
                "Contact: unavailable offline"
            }
        }
    }

    private fun applyTileSetup(setup: OfflineTileRepository.TileSetup) {
        val map = binding.mapView
        map.setUseDataConnection(false)
        if (setup.hasLocalArchive && setup.offlineProvider != null) {
            map.tileProvider = setup.offlineProvider
            map.setTileSource(setup.tileSource)
        }
        // No archive → keep dark canvas + GeoJSON vector basemap (roads/hazards).
        // Do NOT attach MAPNIK — that would attempt CDN fetches.
        map.invalidate()
    }

    private fun drawStaticLayers(pack: OfflineMapLayerRepository.OverlayPack) {
        val map = binding.mapView
        layerOverlays.forEach { map.overlays.remove(it) }
        layerOverlays.clear()

        pack.roads.forEach { road ->
            val line = Polyline(map).apply {
                outlinePaint.color = Color.parseColor("#9CA3AF")
                outlinePaint.strokeWidth = 4f
                outlinePaint.style = Paint.Style.STROKE
                setPoints(road.points)
            }
            layerOverlays += line
            map.overlays.add(0, line)
        }

        pack.floodZones.forEach { zone ->
            zone.rings.forEach { ring ->
                val poly = Polygon(map).apply {
                    fillPaint.color = Color.parseColor("#40007BFF")
                    outlinePaint.color = Color.parseColor("#003D82")
                    outlinePaint.strokeWidth = 3f
                    title = zone.name
                    points = ArrayList(ring)
                }
                layerOverlays += poly
                map.overlays.add(poly)
            }
        }

        pack.landslideZones.forEach { zone ->
            zone.rings.forEach { ring ->
                val poly = Polygon(map).apply {
                    fillPaint.color = Color.parseColor("#40DC3545")
                    outlinePaint.color = Color.parseColor("#DC3545")
                    outlinePaint.strokeWidth = 3f
                    title = zone.name
                    points = ArrayList(ring)
                }
                layerOverlays += poly
                map.overlays.add(poly)
            }
        }
        map.invalidate()
    }

    private fun drawShelters(items: List<ShelterMapItem>) {
        val map = binding.mapView
        shelterMarkers.forEach { map.overlays.remove(it) }
        shelterMarkers.clear()

        val greenIcon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_shelter_marker)

        items.forEach { item ->
            val marker = Marker(map).apply {
                position = GeoPoint(item.shelter.lat, item.shelter.lon)
                title = item.shelter.name
                snippet = "${item.shelter.district} · cap ${item.shelter.capacityPersons}"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = greenIcon
                relatedObject = item
                setOnMarkerClickListener { m, _ ->
                    (m.relatedObject as? ShelterMapItem)?.let { viewModel.selectShelter(it) }
                    true
                }
            }
            shelterMarkers += marker
            map.overlays.add(marker)
        }
        map.invalidate()
    }

    private fun drawRoute(points: List<GeoPoint>) {
        val map = binding.mapView
        routePolyline?.let { map.overlays.remove(it) }
        if (points.size < 2) {
            routePolyline = null
            map.invalidate()
            return
        }
        val line = Polyline(map).apply {
            outlinePaint.color = Color.parseColor("#00C853")
            outlinePaint.strokeWidth = 14f
            setPoints(points)
        }
        routePolyline = line
        map.overlays.add(line)
        runCatching {
            val box = BoundingBox.fromGeoPoints(points)
            map.zoomToBoundingBox(box, true, 80)
        }.onFailure {
            map.controller.animateTo(points.first())
        }
        map.invalidate()
    }

    private fun requestUserLocation() {
        viewLifecycleOwner.lifecycleScope.launch {
            val (lat, lon) = lastLocationCache.getLastKnownCoordinates()
            viewModel.onUserLocation(lat, lon)
            binding.mapView.controller.setCenter(GeoPoint(lat, lon))
            binding.mapView.controller.setZoom(13.0)
        }

        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            enableMyLocationOverlay()
            startLocationUpdates()
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun enableMyLocationOverlay() {
        if (myLocationOverlay == null) {
            myLocationOverlay = MyLocationNewOverlay(
                GpsMyLocationProvider(requireContext()),
                binding.mapView
            ).also {
                it.enableMyLocation()
                it.enableFollowLocation()
                // Accuracy ring around the position puck
                it.isDrawAccuracyEnabled = true
                binding.mapView.overlays.add(it)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (locationUpdatesActive) return
        // One-shot first (works better when GPS is cold / airplane with last fix)
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) onFreshLocation(loc) else applyCachedOrFallbackLocation()
            }
            .addOnFailureListener { applyCachedOrFallbackLocation() }

        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(2_000L)
            .setWaitForAccurateLocation(false)
            .build()

        runCatching {
            fusedLocationClient.requestLocationUpdates(
                request,
                locationCallback,
                Looper.getMainLooper()
            )
            locationUpdatesActive = true
        }.onFailure {
            // Airplane Mode / Play Services unavailable — cache fallback already applied
            applyCachedOrFallbackLocation()
        }
    }

    private fun stopLocationUpdates() {
        if (!locationUpdatesActive) return
        runCatching { fusedLocationClient.removeLocationUpdates(locationCallback) }
        locationUpdatesActive = false
    }

    private fun onFreshLocation(loc: Location) {
        lastLocationCache.save(loc.latitude, loc.longitude)
        viewModel.onUserLocation(loc.latitude, loc.longitude)
        _binding?.mapView?.controller?.animateTo(
            GeoPoint(loc.latitude, loc.longitude),
            14.0,
            800L
        )
    }

    private fun applyCachedOrFallbackLocation() {
        viewLifecycleOwner.lifecycleScope.launch {
            val (lat, lon) = lastLocationCache.getLastKnownCoordinates()
            viewModel.onUserLocation(lat, lon)
            _binding?.mapView?.controller?.animateTo(GeoPoint(lat, lon), 13.0, 800L)
        }
    }

    override fun onResume() {
        super.onResume()
        _binding?.mapView?.onResume()
        myLocationOverlay?.enableMyLocation()
        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startLocationUpdates()
        }
    }

    override fun onPause() {
        stopLocationUpdates()
        myLocationOverlay?.disableMyLocation()
        _binding?.mapView?.onPause()
        super.onPause()
    }

    override fun onDestroyView() {
        stopLocationUpdates()
        myLocationOverlay?.disableMyLocation()
        myLocationOverlay = null
        _binding?.mapView?.onDetach()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private val SRI_LANKA_CENTER = GeoPoint(7.8731, 80.7718)
    }
}
