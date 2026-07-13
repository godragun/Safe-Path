package com.hades.safepath.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.hades.safepath.data.entity.Shelter
import com.hades.safepath.data.model.Alert
import com.hades.safepath.databinding.FragmentEvacuationMapBinding
import com.hades.safepath.location.LastLocationCache
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class EvacuationMapFragment : Fragment() {

    private var _binding: FragmentEvacuationMapBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MapViewModel by activityViewModels()

    @Inject lateinit var lastLocationCache: LastLocationCache

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var mapIsReady = false
    private var pendingAlerts: List<Alert>? = null
    private var pendingShelters: List<Shelter>? = null
    private var userLat: Double? = null
    private var userLng: Double? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) fetchGpsLocation() else applyCachedOrFallbackLocation()
    }

    inner class MapBridge {
        @JavascriptInterface
        fun onMapReady() {
            android.util.Log.d("EvacuationMap", "onMapReady from JS")
            activity?.runOnUiThread { markMapReadyAndFlush() }
        }

        @JavascriptInterface
        fun openGoogleMaps(lat: Double, lng: Double, name: String) {
            activity?.runOnUiThread {
                val encodedName = Uri.encode(name)
                val uri = Uri.parse("google.navigation:q=$lat,$lng")
                val intent = Intent(Intent.ACTION_VIEW, uri)
                intent.setPackage("com.google.android.apps.maps")
                if (intent.resolveActivity(requireActivity().packageManager) != null) {
                    startActivity(intent)
                } else {
                    val genericUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($encodedName)")
                    val genericIntent = Intent(Intent.ACTION_VIEW, genericUri)
                    if (genericIntent.resolveActivity(requireActivity().packageManager) != null) {
                        startActivity(genericIntent)
                    } else {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")
                            )
                        )
                    }
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEvacuationMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        requestUserLocation()
        setupWebView()

        binding.btnMapBack.setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun requestUserLocation() {
        // Show cached/fallback immediately so the blue dot appears even before GPS
        viewLifecycleOwner.lifecycleScope.launch {
            val (lat, lon) = lastLocationCache.getLastKnownCoordinates()
            if (userLat == null) {
                userLat = lat
                userLng = lon
                if (mapIsReady) pushUserLocation(lat, lon)
            }
        }

        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            fetchGpsLocation()
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchGpsLocation() {
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    userLat = loc.latitude
                    userLng = loc.longitude
                    lastLocationCache.save(loc.latitude, loc.longitude)
                    if (mapIsReady) pushUserLocation(loc.latitude, loc.longitude)
                } else {
                    applyCachedOrFallbackLocation()
                }
            }
            .addOnFailureListener { applyCachedOrFallbackLocation() }
    }

    private fun applyCachedOrFallbackLocation() {
        viewLifecycleOwner.lifecycleScope.launch {
            val (lat, lon) = lastLocationCache.getLastKnownCoordinates()
            userLat = lat
            userLng = lon
            if (mapIsReady) pushUserLocation(lat, lon)
        }
    }

    private fun pushUserLocation(lat: Double, lng: Double) {
        val web = _binding?.webViewMap ?: return
        web.evaluateJavascript("setUserLocation($lat, $lng);", null)
    }

    private fun markMapReadyAndFlush() {
        if (_binding == null) return
        mapIsReady = true
        userLat?.let { lat -> userLng?.let { lng -> pushUserLocation(lat, lng) } }
        val shelters = pendingShelters ?: viewModel.shelters.value
        pendingShelters = null
        val alerts = pendingAlerts ?: viewModel.activeAlerts.value
        pendingAlerts = null
        redrawMarkers(alerts.orEmpty(), shelters.orEmpty())
    }

    private fun redrawMarkers(alerts: List<Alert>, shelters: List<Shelter>) {
        val web = _binding?.webViewMap ?: return
        web.evaluateJavascript("clearHazardMarkers();", null)
        addShelterMarkers(shelters)
        injectAlerts(alerts)
        web.evaluateJavascript("fitAlerts();", null)
    }

    @Suppress("SetJavaScriptEnabled")
    private fun setupWebView() {
        binding.webViewMap.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(true)
            builtInZoomControls = false
            displayZoomControls = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
        }
        binding.webViewMap.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        binding.webViewMap.addJavascriptInterface(MapBridge(), "SafePathBridge")

        binding.webViewMap.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                consoleMessage?.let {
                    android.util.Log.d(
                        "WebViewConsole",
                        "${it.message()} -- line ${it.lineNumber()}"
                    )
                }
                return true
            }
        }

        binding.webViewMap.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // Backup if JS onMapReady never fires (CDN / timing)
                if (!mapIsReady) {
                    binding.webViewMap.evaluateJavascript(
                        "if (window.SafePathBridge) { SafePathBridge.onMapReady(); }",
                        null
                    )
                }
                viewModel.loadActiveAlerts()
            }
        }

        binding.webViewMap.loadUrl("file:///android_asset/map.html")

        viewModel.activeAlerts.observe(viewLifecycleOwner) { alerts ->
            val count = alerts.size
            binding.tvActiveAlertCount.text =
                "$count active alert${if (count == 1) "" else "s"}"
            if (mapIsReady) {
                redrawMarkers(alerts, viewModel.shelters.value.orEmpty())
            } else {
                pendingAlerts = alerts
            }
        }

        viewModel.shelters.observe(viewLifecycleOwner) { shelters ->
            if (mapIsReady) {
                redrawMarkers(viewModel.activeAlerts.value.orEmpty(), shelters)
            } else {
                pendingShelters = shelters
            }
        }
    }

    private fun injectAlerts(alerts: List<Alert>) {
        alerts.forEach { alert ->
            if (alert.latitude == 0.0 && alert.longitude == 0.0) return@forEach
            val type = alert.type.sanitize()
            val severity = alert.severity.sanitize()
            val district = alert.district.sanitize()
            val desc = alert.description.sanitize()
            binding.webViewMap.evaluateJavascript(
                "addAlertMarker(${alert.latitude}, ${alert.longitude}, " +
                    "'$type', '$severity', '$district', '$desc');",
                null
            )
        }
    }

    private fun addShelterMarkers(shelters: List<Shelter>) {
        shelters.forEach { shelter ->
            binding.webViewMap.evaluateJavascript(
                "addShelterMarker(${shelter.lat}, ${shelter.lon}, '${shelter.name.sanitize()}');",
                null
            )
        }
    }

    private fun String.sanitize() =
        replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ").replace("\r", " ")

    override fun onDestroyView() {
        mapIsReady = false
        super.onDestroyView()
        _binding = null
    }
}
