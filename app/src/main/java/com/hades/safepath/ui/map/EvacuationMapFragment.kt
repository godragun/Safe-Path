package com.hades.safepath.ui.map

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.hades.safepath.data.model.Alert
import com.hades.safepath.data.entity.Shelter
import com.hades.safepath.databinding.FragmentEvacuationMapBinding
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class EvacuationMapFragment : Fragment() {

    private var _binding: FragmentEvacuationMapBinding? = null
    private val binding get() = _binding!!
    private val viewModel: MapViewModel by activityViewModels()
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var mapIsReady = false
    private var pendingAlerts: List<Alert>? = null
    private var pendingShelters: List<Shelter>? = null
    private var userLat: Double? = null
    private var userLng: Double? = null

    /** Bridge so JavaScript can signal back to Android */
    inner class MapBridge {
        @JavascriptInterface
        fun onMapReady() {
            android.util.Log.d("EvacuationMap", "onMapReady called from JS!")
            activity?.runOnUiThread {
                mapIsReady = true
                android.util.Log.d("EvacuationMap", "Injecting pending alerts: ${pendingAlerts?.size}")
                // Push user location into the map if we already have it
                userLat?.let { lat -> userLng?.let { lng -> pushUserLocation(lat, lng) } }
                // Inject any alerts that arrived before the map was ready
                pendingAlerts?.let { injectAlerts(it) }
                pendingAlerts = null
                pendingShelters?.let { addShelterMarkers(it) }
                pendingShelters = null
            }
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
                        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng"))
                        startActivity(browserIntent)
                    }
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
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
        if (ContextCompat.checkSelfPermission(
                requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        userLat = loc.latitude
                        userLng = loc.longitude
                        // If map is already ready, push location now
                        if (mapIsReady) pushUserLocation(loc.latitude, loc.longitude)
                    }
                }
        }
    }

    private fun pushUserLocation(lat: Double, lng: Double) {
        binding.webViewMap.evaluateJavascript(
            "setUserLocation($lat, $lng);", null
        )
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

        // Register the JavaScript ↔ Android bridge
        binding.webViewMap.addJavascriptInterface(MapBridge(), "SafePathBridge")

        binding.webViewMap.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                consoleMessage?.let {
                    android.util.Log.d("WebViewConsole", "${it.message()} -- From line ${it.lineNumber()} of ${it.sourceId()}")
                }
                return true
            }
        }

        binding.webViewMap.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // Start loading alerts from Supabase
                viewModel.loadActiveAlerts()
            }
        }

        binding.webViewMap.loadUrl("file:///android_asset/map.html")

        // Watch for alert data — inject when map is ready
        viewModel.activeAlerts.observe(viewLifecycleOwner) { alerts ->
            val count = alerts.size
            binding.tvActiveAlertCount.text =
                "$count active alert${if (count == 1) "" else "s"}"

            if (mapIsReady) {
                binding.webViewMap.evaluateJavascript("clearAllMarkers();", null)
                // re-add shelters if already loaded
                viewModel.shelters.value?.let { addShelterMarkers(it) }
                injectAlerts(alerts)
            } else {
                pendingAlerts = alerts
            }
        }

        viewModel.shelters.observe(viewLifecycleOwner) { shelters ->
            if (mapIsReady) {
                addShelterMarkers(shelters)
            } else {
                pendingShelters = shelters
            }
        }
    }

    private fun injectAlerts(alerts: List<Alert>) {
        android.util.Log.d("EvacuationMap", "injectAlerts called with ${alerts.size} alerts")
        alerts.forEach { alert ->
            // Skip alerts with no location data
            if (alert.latitude == 0.0 && alert.longitude == 0.0) return@forEach

            val type     = alert.type.sanitize()
            val severity = alert.severity.sanitize()
            val district = alert.district.sanitize()
            val desc     = alert.description.sanitize()

            android.util.Log.d("EvacuationMap", "Injecting alert: lat=${alert.latitude}, lng=${alert.longitude}")

            binding.webViewMap.evaluateJavascript(
                "addAlertMarker(${alert.latitude}, ${alert.longitude}, " +
                "'$type', '$severity', '$district', '$desc');",
                null
            )
        }
        android.util.Log.d("EvacuationMap", "Calling fitAlerts()")
        binding.webViewMap.evaluateJavascript("fitAlerts();", null)
    }

    private fun addShelterMarkers(shelters: List<Shelter>) {
        shelters.forEach { shelter ->
            binding.webViewMap.evaluateJavascript(
                "addShelterMarker(${shelter.lat}, ${shelter.lon}, '${shelter.name.sanitize()}');", null
            )
        }
    }

    // Remove single-quotes, newlines — prevents JS injection / syntax errors
    private fun String.sanitize() =
        replace("'", "\\'").replace("\n", " ").replace("\r", " ")

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
