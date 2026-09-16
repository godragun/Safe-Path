package com.hades.safepath.routing

import android.content.Context
import android.util.Log
import com.hades.safepath.data.SafePathDatabase
import com.hades.safepath.data.entity.Shelter
import com.hades.safepath.data.model.DisasterType
import com.hades.safepath.data.model.RouteNode
import com.hades.safepath.data.repository.ShelterRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Offline-first evacuation routing engine.
 *
 * Requires [initialise] to be called once before any route calculations.
 * All operations run on [Dispatchers.IO] and produce zero outbound network calls.
 *
 * @param context Android context for asset loading.
 * @param db      SafePath Room database for shelter queries.
 */
class RoutingEngine(
    private val context: Context,
    private val db: SafePathDatabase
) {

    private val TAG = "RoutingEngine"

    private lateinit var graph: RoadGraph
    private val shelterRepository = ShelterRepository(db.shelterDao())
    private val hazardRepository = com.hades.safepath.data.repository.HazardRepository(db.hazardEventDao())

    // -------------------------------------------------------------------------
    // Initialisation
    // -------------------------------------------------------------------------

    /**
     * Loads GeoJSON assets and builds the in-memory road graph.
     *
     * Must be called before [calculateEvacuationRoute] or [findNearestShelter].
     * Safe to call multiple times — rebuilds the graph each time.
     */
    suspend fun initialise() = withContext(Dispatchers.IO) {
        Log.d(TAG, "Initialising routing engine...")

        val roadFeatures = HazardMapLoader.getRoadNetwork(context)
        val floodFeatures = HazardMapLoader.getHazardRoads(context)
        val landslideFeatures = HazardMapLoader.getLandslideZones(context)

        graph = GraphBuilder.buildFromGeoJson(roadFeatures, floodFeatures, landslideFeatures)

        Log.d(TAG, "Routing engine ready: ${graph.nodes.size} nodes")
    }

    // -------------------------------------------------------------------------
    // Route calculation
    // -------------------------------------------------------------------------

    /**
     * Calculates the safest evacuation route from the user's position to the
     * nearest shelter, avoiding all hazardous edges.
     *
     * @param userLat     User's current latitude.
     * @param userLon     User's current longitude.
     * @param disasterType The active disaster type (used for shelter selection in future).
     * @return Ordered list of [RouteNode]s from user position to shelter,
     *         or an empty list if no safe path exists.
     */
    suspend fun calculateEvacuationRoute(
        userLat: Double,
        userLon: Double,
        disasterType: DisasterType
    ): List<RouteNode> = withContext(Dispatchers.IO) {
        check(::graph.isInitialized) { "RoutingEngine not initialised — call initialise() first" }

        val shelter = findNearestShelter(userLat, userLon)
        Log.d(TAG, "Routing to shelter: ${shelter.name} (${shelter.lat}, ${shelter.lon})")

        val startId = graph.findNearestNodeId(userLat, userLon)
        val endId = graph.findNearestNodeId(shelter.lat, shelter.lon)

        if (startId == -1L || endId == -1L) {
            Log.w(TAG, "Graph is empty — cannot compute route")
            return@withContext emptyList()
        }

        val activeHazards = hazardRepository.getActiveHazards(System.currentTimeMillis())
        val path = Dijkstra.shortestPath(graph, startId, endId, activeHazards)

        if (path.isEmpty()) {
            Log.w(TAG, "No safe path found from ($userLat,$userLon) to shelter ${shelter.name}")
        }

        path.map { node -> RouteNode(nodeId = node.id, lat = node.lat, lon = node.lon) }
    }

    // -------------------------------------------------------------------------
    // Shelter lookup
    // -------------------------------------------------------------------------

    /**
     * Returns the nearest verified shelter to (userLat, userLon) using
     * Haversine distance.
     *
     * Falls back to the first available shelter if the DB is empty.
     *
     * @throws IllegalStateException if no shelters are seeded in the database.
     */
    suspend fun findNearestShelter(userLat: Double, userLon: Double): Shelter =
        withContext(Dispatchers.IO) {
            val shelters = shelterRepository.getAllShelters()
            check(shelters.isNotEmpty()) {
                "No shelters in database — ensure DB seed ran on first launch"
            }

            val candidates = shelters.map { Pair(it.lat, it.lon) }
            val nearestIndex = GeoUtils.findNearestPoint(userLat, userLon, candidates)

            shelters[nearestIndex].also {
                Log.d(TAG, "Nearest shelter: ${it.name} (${it.lat}, ${it.lon})")
            }
        }
}
