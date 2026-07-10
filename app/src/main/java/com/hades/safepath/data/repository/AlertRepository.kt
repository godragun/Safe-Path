package com.hades.safepath.data.repository

import com.hades.safepath.data.local.AlertDao
import com.hades.safepath.data.model.Alert
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class AlertRepository @Inject constructor(
    private val alertDao: AlertDao
) {
    private val db = com.hades.safepath.data.remote.SupabaseClient.client.postgrest
    private val realtime = com.hades.safepath.data.remote.SupabaseClient.client.realtime

    // Local DB methods (kept for HomeViewModel)
    fun getCurrentAlert(): Flow<Alert?> = alertDao.getCurrentAlert()
    fun getLastAlert(): Flow<Alert?> = alertDao.getLastAlert()

    suspend fun saveAlert(alert: Alert) {
        alertDao.insertAlert(alert)
    }

    @kotlinx.serialization.Serializable
    private data class AlertInsert(
        val type: String,
        val severity: String,
        val description: String,
        val latitude: Double,
        val longitude: Double,
        val district: String,
        @kotlinx.serialization.SerialName("user_id") val userId: String,
        @kotlinx.serialization.SerialName("is_active") val isActive: Boolean
    )

    // Supabase: Submit a new alert from this user's location
    suspend fun reportAlert(
        type: String,
        severity: String,
        description: String,
        latitude: Double,
        longitude: Double,
        district: String
    ): Result<Unit> {
        return try {
            val insertModel = AlertInsert(
                type = type,
                severity = severity,
                description = description,
                latitude = latitude,
                longitude = longitude,
                district = district,
                userId = com.hades.safepath.data.remote.SupabaseClient.client.auth.currentSessionOrNull()?.user?.id ?: "anon",
                isActive = true
            )
            db["alerts"].insert(insertModel)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Supabase: Get all active alerts (to show on map)
    suspend fun getActiveAlerts(): List<Alert> {
        return try {
            db["alerts"].select {
                filter { eq("is_active", true) }
                order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
                limit(50)
            }.decodeList<Alert>()
        } catch (e: Exception) {
            emptyList()
        }
    }

    // Supabase: Real-time stream of new alerts
    fun observeAlerts(): Flow<List<Alert>> = kotlinx.coroutines.flow.flow {
        val channel = realtime.channel("alerts-channel")
        channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "alerts"
        }.collect { _ ->
            emit(getActiveAlerts())
        }
        channel.subscribe()
    }
}
