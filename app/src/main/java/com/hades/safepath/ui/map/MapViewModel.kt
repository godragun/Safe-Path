package com.hades.safepath.ui.map

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hades.safepath.data.model.Alert
import com.hades.safepath.data.repository.AlertRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.hades.safepath.data.repository.ShelterRepository
import com.hades.safepath.data.entity.Shelter

@HiltViewModel
class MapViewModel @Inject constructor(
    private val alertRepository: AlertRepository,
    private val shelterRepository: ShelterRepository
) : ViewModel() {

    private val _activeAlerts = MutableLiveData<List<Alert>>(emptyList())
    val activeAlerts: LiveData<List<Alert>> = _activeAlerts

    private val _shelters = MutableLiveData<List<Shelter>>(emptyList())
    val shelters: LiveData<List<Shelter>> = _shelters

    private val _loading = MutableLiveData<Boolean>()
    val loading: LiveData<Boolean> = _loading

    fun loadActiveAlerts() {
        viewModelScope.launch {
            _loading.value = true
            try {
                // Shelters are local Room data — load even if cloud alerts fail
                val dbShelters = shelterRepository.getAllShelters()
                Log.d("MapViewModel", "Loaded ${dbShelters.size} shelters")
                _shelters.value = dbShelters

                val alerts = alertRepository.getActiveAlerts()
                Log.d("MapViewModel", "Loaded ${alerts.size} alerts")
                alerts.forEach { a ->
                    Log.d("MapViewModel", "Alert ${a.id} at ${a.latitude}, ${a.longitude}")
                }
                _activeAlerts.value = alerts
            } catch (e: Exception) {
                Log.e("MapViewModel", "Error loading data: ${e.message}", e)
                _activeAlerts.value = emptyList()
            } finally {
                _loading.value = false
            }
        }
    }
}
