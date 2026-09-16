package com.hades.safepath.ui.hardware

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hades.safepath.data.entity.HazardNodeEntity
import com.hades.safepath.data.repository.HazardNodeRepository
import com.hades.safepath.hardware.MockHazardNodeSimulator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class NodeDashboardViewModel @Inject constructor(
    private val hazardNodeRepository: HazardNodeRepository,
    private val simulator: MockHazardNodeSimulator
) : ViewModel() {

    val nodes: StateFlow<List<HazardNodeEntity>> = hazardNodeRepository.observeAllNodes()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun startSimulator() {
        simulator.startSimulation()
    }

    fun stopSimulator() {
        simulator.stopSimulation()
    }
}
