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
 * Hazardous GeoJSON edges are assigned infinite cost (skipped) by Dijkstra;
 * dynamic Room hazards receive multiplicative penalties.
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

    fun isInitialised(): Boolean = ::graph.isInitialized

    // -------------------------------------------------------------------------
    // Route calculation
    // -------------------------------------------------------------------------

    /**
     * Calculates the safest evacuation route from the user's position to the
     * nearest verified shelter, avoiding all hazardous edges.
     */
    suspend fun calculateEvacuationRoute(
        userLat: Double,
        userLon: Double,
        disasterType: DisasterType
    ): List<RouteNode> = withContext(Dispatchers.IO) {
        check(::graph.isInitialized) { "RoutingEngine not initialised — call initialise() first" }

        val shelter = findNearestShelter(userLat, userLon)
        Log.d(TAG, "Routing to nearest shelter: ${shelter.name} (disaster=$disasterType)")
        pathToShelter(userLat, userLon, shelter)
    }

    /**
     * Calculates a hazard-aware route from the user to a specific shelter.
     */
    suspend fun calculateRouteToShelter(
        userLat: Double,
        userLon: Double,
        shelter: Shelter
    ): List<RouteNode> = withContext(Dispatchers.IO) {
        check(::graph.isInitialized) { "RoutingEngine not initialised — call initialise() first" }
        Log.d(TAG, "Routing to selected shelter: ${shelter.name}")
        pathToShelter(userLat, userLon, shelter)
    }

    private suspend fun pathToShelter(
        userLat: Double,
        userLon: Double,
        shelter: Shelter
    ): List<RouteNode> {
        val startId = graph.findNearestNodeId(userLat, userLon)
        val endId = graph.findNearestNodeId(shelter.lat, shelter.lon)

        if (startId == -1L || endId == -1L) {
            Log.w(TAG, "Graph is empty — cannot compute route")
            return emptyList()
        }

        val activeHazards = hazardRepository.getActiveHazards(System.currentTimeMillis())
        val path = Dijkstra.shortestPath(graph, startId, endId, activeHazards)

        if (path.isEmpty()) {
            Log.w(TAG, "No safe path found from ($userLat,$userLon) to shelter ${shelter.name}")
        }

        return path.map { node -> RouteNode(nodeId = node.id, lat = node.lat, lon = node.lon) }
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
            val shelters = shelterRepository.getAllActiveShelters().ifEmpty {
                shelterRepository.getAllShelters()
            }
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
