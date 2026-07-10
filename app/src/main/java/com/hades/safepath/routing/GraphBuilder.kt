package com.hades.safepath.routing

import android.util.Log
import org.json.JSONArray

/**
 * Builds a [RoadGraph] from GeoJSON feature arrays.
 *
 * Road network features must be LineString geometry.
 * Hazard zones (flood and landslide) are used to flag edges as [Edge.isHazardous].
 */
object GraphBuilder {

    private const val TAG = "GraphBuilder"

    /**
     * Converts a geographic coordinate to a stable Long node ID.
     * Uses 6 decimal places of precision (~0.1m accuracy).
     */
    fun coordToId(lat: Double, lon: Double): Long {
        val latPart = (lat * 1_000_000).toLong()
        val lonPart = (lon * 1_000_000).toLong()
        return latPart * 1_000_000L + lonPart
    }

    /**
     * Builds a [RoadGraph] from GeoJSON feature arrays.
     *
     * @param roadFeatures      Features array from road_network.geojson (LineString only).
     * @param floodFeatures     Features array from flood_zones.geojson.
     * @param landslideFeatures Features array from landslide_zones.geojson.
     * @return A fully populated [RoadGraph] with hazard flags set.
     */
    fun buildFromGeoJson(
        roadFeatures: JSONArray,
        floodFeatures: JSONArray,
        landslideFeatures: JSONArray
    ): RoadGraph {
        val graph = RoadGraph()
        var edgeCount = 0
        var hazardousCount = 0
        var skippedFeatures = 0

        for (i in 0 until roadFeatures.length()) {
            val feature = roadFeatures.optJSONObject(i)
            if (feature == null) {
                skippedFeatures++
                continue
            }

            val geometry = feature.optJSONObject("geometry")
            if (geometry == null) {
                Log.w(TAG, "Feature $i missing geometry — skipping")
                skippedFeatures++
                continue
            }

            val type = geometry.optString("type")
            if (type != "LineString") {
                Log.d(TAG, "Feature $i is $type (not LineString) — skipping")
                skippedFeatures++
                continue
            }

            val coords = geometry.optJSONArray("coordinates")
            if (coords == null) {
                Log.w(TAG, "Feature $i LineString has no coordinates — skipping")
                skippedFeatures++
                continue
            }

            // Process consecutive coordinate pairs as edges
            for (j in 0 until coords.length() - 1) {
                val fromCoord = coords.optJSONArray(j) ?: continue
                val toCoord = coords.optJSONArray(j + 1) ?: continue

                // GeoJSON coordinates are [lon, lat]
                val fromLon = fromCoord.optDouble(0, Double.NaN)
                val fromLat = fromCoord.optDouble(1, Double.NaN)
                val toLon = toCoord.optDouble(0, Double.NaN)
                val toLat = toCoord.optDouble(1, Double.NaN)

                if (fromLat.isNaN() || fromLon.isNaN() || toLat.isNaN() || toLon.isNaN()) {
                    Log.w(TAG, "Feature $i coord $j has NaN values — skipping edge")
                    continue
                }

                val fromId = coordToId(fromLat, fromLon)
                val toId = coordToId(toLat, toLon)

                graph.addNode(Node(fromId, fromLat, fromLon))
                graph.addNode(Node(toId, toLat, toLon))

                val weight = GeoUtils.distanceMeters(fromLat, fromLon, toLat, toLon)

                // Edge is hazardous if either endpoint falls in a hazard zone
                val hazardous =
                    GeoUtils.isPointInFloodZone(fromLat, fromLon, floodFeatures) ||
                    GeoUtils.isPointInFloodZone(toLat, toLon, floodFeatures) ||
                    GeoUtils.isPointInLandslideZone(fromLat, fromLon, landslideFeatures) ||
                    GeoUtils.isPointInLandslideZone(toLat, toLon, landslideFeatures)

                graph.addEdge(
                    Edge(
                        fromId = fromId,
                        toId = toId,
                        weightMeters = weight,
                        isHazardous = hazardous
                    )
                )

                edgeCount++
                if (hazardous) hazardousCount++
            }
        }

        Log.d(
            TAG,
            "Graph built: ${graph.nodes.size} nodes, $edgeCount edges " +
                "($hazardousCount hazardous), $skippedFeatures features skipped"
        )

        return graph
    }
}
