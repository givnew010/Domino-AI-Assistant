package com.domino.aiassistant.vision

import android.graphics.RectF
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Reconstructs the domino chain on the board from spatially detected tiles,
 * determines leftOpenEnd and rightOpenEnd, and flags disconnected or mismatched links.
 */
class BoardChainAnalyzer {

    fun analyze(boardTiles: List<DetectedDominoTile>): BoardChainResult {
        if (boardTiles.isEmpty()) {
            return BoardChainResult(
                orderedTiles = emptyList(),
                leftOpenEnd = null,
                rightOpenEnd = null,
                hasInconsistency = false
            )
        }

        if (boardTiles.size == 1) {
            val only = boardTiles.first()
            return BoardChainResult(
                orderedTiles = listOf(only),
                leftOpenEnd = only.tile.left,
                rightOpenEnd = only.tile.right,
                hasInconsistency = false
            )
        }

        // Estimate unit half-tile normalized width from detected board tiles
        val medianShort = boardTiles.map {
            min(it.boundsNormalized.width(), it.boundsNormalized.height())
        }.sorted()[boardTiles.size / 2].coerceAtLeast(0.03f)

        val maxNeighborGap = medianShort * 0.95f

        // Build spatial adjacency graph using bounding-box edge gap
        val n = boardTiles.size
        val adj = Array(n) { mutableListOf<Int>() }
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val gap = rectEdgeDistance(boardTiles[i].boundsNormalized, boardTiles[j].boundsNormalized)
                if (gap <= maxNeighborGap) {
                    adj[i].add(j)
                    adj[j].add(i)
                }
            }
        }

        // Check connectivity
        val visited = BooleanArray(n)
        val dfsOrder = mutableListOf<Int>()
        val endpoints = (0 until n).filter { adj[it].size <= 1 }
        val startNode = endpoints.minByOrNull { boardTiles[it].boundsNormalized.centerX() }
            ?: (0 until n).minBy { boardTiles[it].boundsNormalized.centerX() }

        dfsChain(startNode, adj, visited, dfsOrder)

        val disconnected = visited.any { !it }
        if (disconnected) {
            // Fall back to left-to-right spatial endpoints while marking inconsistency
            val sorted = boardTiles.sortedWith(
                compareBy<DetectedDominoTile> { it.boundsNormalized.centerX() }
                    .thenBy { it.boundsNormalized.centerY() }
            )
            val first = sorted.first()
            val last = sorted.last()
            return BoardChainResult(
                orderedTiles = sorted,
                leftOpenEnd = first.tile.left,
                rightOpenEnd = last.tile.right,
                hasInconsistency = true,
                inconsistencyMessage = "بعض قطع الميدان غير متصلة بالسلسلة — يرجى المراجعة"
            )
        }

        val ordered = dfsOrder.map { boardTiles[it] }
        val (leftEnd, rightEnd, mismatch) = traceOpenEnds(ordered)

        return BoardChainResult(
            orderedTiles = ordered,
            leftOpenEnd = leftEnd,
            rightOpenEnd = rightEnd,
            hasInconsistency = mismatch,
            inconsistencyMessage = if (mismatch) {
                "يوجد تعارض في أرقام الربط على سلسلة الميدان — يرجى التصحيح اليدوي"
            } else {
                null
            }
        )
    }

    private fun dfsChain(
        node: Int,
        adj: Array<MutableList<Int>>,
        visited: BooleanArray,
        order: MutableList<Int>
    ) {
        visited[node] = true
        order.add(node)
        val nextCandidates = adj[node].filter { !visited[it] }
            .sortedBy { adj[it].size }
        for (next in nextCandidates) {
            if (!visited[next]) {
                dfsChain(next, adj, visited, order)
            }
        }
    }

    private fun traceOpenEnds(ordered: List<DetectedDominoTile>): Triple<Int, Int, Boolean> {
        val first = ordered.first()
        val second = ordered[1]

        // Choose which half of `first` connects to `second`
        val firstLeftMatches = first.tile.left == second.tile.left || first.tile.left == second.tile.right
        val firstRightMatches = first.tile.right == second.tile.left || first.tile.right == second.tile.right

        val (startOpenEnd, initialInward) = when {
            firstRightMatches && !firstLeftMatches -> first.tile.left to first.tile.right
            firstLeftMatches && !firstRightMatches -> first.tile.right to first.tile.left
            firstRightMatches -> first.tile.left to first.tile.right
            else -> return Triple(first.tile.left, ordered.last().tile.right, true)
        }

        var currentExposed = initialInward
        var mismatch = false
        for (i in 1 until ordered.size) {
            val tile = ordered[i].tile
            currentExposed = when (currentExposed) {
                tile.left -> tile.right
                tile.right -> tile.left
                else -> {
                    mismatch = true
                    tile.right
                }
            }
        }
        return Triple(startOpenEnd, currentExposed, mismatch)
    }

    private fun rectEdgeDistance(a: RectF, b: RectF): Float {
        val dx = max(0f, max(b.left - a.right, a.left - b.right))
        val dy = max(0f, max(b.top - a.bottom, a.top - b.bottom))
        return hypot(dx, dy)
    }
}
