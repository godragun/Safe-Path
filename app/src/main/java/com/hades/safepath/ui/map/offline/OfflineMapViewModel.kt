package com.hades.safepath.ui.map.offline

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hades.safepath.data.entity.Shelter
import com.hades.safepath.data.model.DisasterType
import com.hades.safepath.data.model.RouteNode
import com.hades.safepath.data.repository.ShelterRepository
import com.hades.safepath.map.offline.OfflineMapLayerRepository
import com.hades.safepath.map.offline.OfflineTileRepository
import com.hades.safepath.routing.GeoUtils
import com.hades.safepath.routing.RoutingEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShelterMapItem(
    val shelter: Shelter,
    val distanceMeters: Double?
)

@HiltViewModel
class OfflineMapViewModel @Inject constructor(
    private val tileRepository: OfflineTileRepository,
    private val layerRepository: OfflineMapLayerRepository,
    private val shelterRepository: ShelterRepository,
    private val routingEngine: RoutingEngine
) : ViewModel() {

    private val _tileSetup = MutableLiveData<OfflineTileRepository.TileSetup?>()
    val tileSetup: LiveData<OfflineTileRepository.TileSetup?> = _tileSetup

    private val _overlays = MutableLiveData<OfflineMapLayerRepository.OverlayPack?>()
    val overlays: LiveData<OfflineMapLayerRepository.OverlayPack?> = _overlays

    private val _shelters = MutableLiveData<List<ShelterMapItem>>(emptyList())
    val shelters: LiveData<List<ShelterMapItem>> = _shelters

    private val _route = MutableLiveData<List<RouteNode>>(emptyList())
    val route: LiveData<List<RouteNode>> = _route

    private val _selectedShelter = MutableLiveData<ShelterMapItem?>()
    val selectedShelter: LiveData<ShelterMapItem?> = _selectedShelter

    private val _status = MutableLiveData("Preparing offline map…")
    val status: LiveData<String> = _status

    private val _ready = MutableLiveData(false)
    val ready: LiveData<Boolean> = _ready

    private var userLat: Double? = null
    private var userLon: Double? = null

    fun initializeOfflineMap() {
        viewModelScope.launch {
            try {
                _status.value = "Configuring tile cache…"
                val tiles = tileRepository.prepare()
                _tileSetup.value = tiles

                _status.value = "Loading hazard & road layers…"
                val layers = layerRepository.loadOverlays()
                _overlays.value = layers

                _status.value = "Initialising routing graph…"
                routingEngine.initialise()

                refreshShelters()
                _status.value = tiles.message
                _ready.value = true
            } catch (e: Exception) {
                Log.e(TAG, "Offline map init failed", e)
                _status.value = "Offline map init error: ${e.message}"
                _ready.value = false
            }
        }
    }

    fun onUserLocation(lat: Double, lon: Double) {
        userLat = lat
        userLon = lon
        refreshShelters()
    }

    fun selectShelter(item: ShelterMapItem) {
        _selectedShelter.value = item
    }

    fun clearShelterSelection() {
        _selectedShelter.value = null
    }

    fun calculateEvacuationRoute() {
        val lat = userLat ?: return
        val lon = userLon ?: return
        viewModelScope.launch {
            try {
                _status.value = "Calculating safe route…"
                val path = routingEngine.calculateEvacuationRoute(lat, lon, DisasterType.FLOOD)
                _route.value = path
                if (path.isNotEmpty()) {
                    val nearest = routingEngine.findNearestShelter(lat, lon)
                    _selectedShelter.value = ShelterMapItem(
                        shelter = nearest,
                        distanceMeters = GeoUtils.distanceMeters(lat, lon, nearest.lat, nearest.lon)
                    )
                }
                _status.value = if (path.isEmpty()) {
                    "No safe path found — all corridors may be hazardous."
                } else {
                    "Route ready (${path.size} nodes)."
                }
            } catch (e: Exception) {
                Log.e(TAG, "Route failed", e)
                _route.value = emptyList()
                _status.value = "Routing failed: ${e.message}"
            }
        }
    }

    fun routeToShelter(shelter: Shelter) {
        val lat = userLat ?: return
        val lon = userLon ?: return
        viewModelScope.launch {
            try {
                _status.value = "Routing to ${shelter.name}…"
                val path = routingEngine.calculateRouteToShelter(lat, lon, shelter)
                _route.value = path
                _selectedShelter.value = ShelterMapItem(
                    shelter = shelter,
                    distanceMeters = GeoUtils.distanceMeters(lat, lon, shelter.lat, shelter.lon)
                )
                _status.value = if (path.isEmpty()) {
                    "No safe path to ${shelter.name}."
                } else {
                    "Route to ${shelter.name} (${path.size} nodes)."
                }
            } catch (e: Exception) {
                Log.e(TAG, "Route to shelter failed", e)
                _status.value = "Routing failed: ${e.message}"
            }
        }
    }

    private fun refreshShelters() {
        viewModelScope.launch {
            val list = shelterRepository.getAllActiveShelters().ifEmpty {
                shelterRepository.getAllShelters()
            }
            val lat = userLat
            val lon = userLon
            _shelters.value = list.map { s ->
                ShelterMapItem(
                    shelter = s,
                    distanceMeters = if (lat != null && lon != null) {
                        GeoUtils.distanceMeters(lat, lon, s.lat, s.lon)
                    } else null
                )
            }.sortedBy { it.distanceMeters ?: Double.MAX_VALUE }
        }
    }

    companion object {
        private const val TAG = "OfflineMapViewModel"
    }
}
