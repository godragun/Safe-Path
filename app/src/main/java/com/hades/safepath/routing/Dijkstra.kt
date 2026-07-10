package com.hades.safepath.routing

import android.util.Log
import java.util.PriorityQueue

/**
 * Standard Dijkstra shortest-path algorithm for [RoadGraph].
 *
 * Safety invariant (R3 criterion 7):
 *   Edges where [Edge.isHazardous] == true are COMPLETELY SKIPPED from the
 *   search space. They are never relaxed, never traversed, and never appear
 *   in the returned path — regardless of whether they would produce a shorter
 *   route. If the only available path is hazardous, [shortestPath] returns
 *   an empty list.
 */
object Dijkstra {

    private const val TAG = "Dijkstra"

    /**
     * Finds the shortest safe path from [startId] to [endId] in [graph].
     *
     * @param graph   The road graph to search.
     * @param startId Node ID of the origin.
     * @param endId   Node ID of the destination.
     * @return Ordered list of [Node]s from start to end (inclusive),
     *         or an empty list if no safe path exists.
     */
    fun shortestPath(graph: RoadGraph, startId: Long, endId: Long): List<Node> {
        if (!graph.nodes.containsKey(startId)) {
            Log.w(TAG, "Start node $startId not in graph — returning empty path")
            return emptyList()
        }
        if (!graph.nodes.containsKey(endId)) {
            Log.w(TAG, "End node $endId not in graph — returning empty path")
            return emptyList()
        }
        if (startId == endId) {
            return listOf(graph.nodes[startId]!!)
        }

        // dist[nodeId] = best known distance from start
        val dist = mutableMapOf<Long, Double>().withDefault { Double.MAX_VALUE }
        // prev[nodeId] = predecessor node ID on the best path
        val prev = mutableMapOf<Long, Long>()

        dist[startId] = 0.0

        // Min-heap: (nodeId, distanceFromStart)
        val queue = PriorityQueue<Pair<Long, Double>>(compareBy { it.second })
        queue.add(Pair(startId, 0.0))

        val visited = mutableSetOf<Long>()

        while (queue.isNotEmpty()) {
            val (currentId, currentDist) = queue.poll()

            if (currentId in visited) continue
            visited.add(currentId)

            if (currentId == endId) break  // early exit

            for (edge in graph.getNeighbours(currentId)) {
                // SAFETY CRITICAL: skip hazardous edges entirely (R3 criterion 7)
                if (edge.isHazardous) continue

                val neighbourId = edge.toId
                if (neighbourId in visited) continue

                val newDist = currentDist + edge.weightMeters
                if (newDist < dist.getValue(neighbourId)) {
                    dist[neighbourId] = newDist
                    prev[neighbourId] = currentId
                    queue.add(Pair(neighbourId, newDist))
                }
            }
        }

        // Check if destination was reached
        if (!prev.containsKey(endId) && startId != endId) {
            Log.w(TAG, "No safe path from $startId to $endId — all paths may be hazardous or disconnected")
            return emptyList()
        }

        // Reconstruct path by walking prev map backwards
        val path = mutableListOf<Node>()
        var current: Long? = endId
        while (current != null) {
            graph.nodes[current]?.let { path.add(0, it) }
            current = prev[current]
        }

        Log.d(TAG, "Path found: ${path.size} nodes, total dist=${dist.getValue(endId).toInt()}m")
        return path
    }
}
