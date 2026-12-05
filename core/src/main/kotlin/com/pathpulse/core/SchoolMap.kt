package com.pathpulse.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.PriorityQueue

@Serializable
data class SchoolLocation(
    val id: String,
    val name: String,
    val type: String = "other",
    val floor: Int = 0,
    val aliases: List<String> = emptyList(),
)

@Serializable
data class SchoolConnection(
    val from: String,
    val to: String,
    val steps: Int = 10,
    val instruction: String,
    val turn: String = "straight",
    @SerialName("back_instruction") val backInstruction: String? = null,
    @SerialName("back_turn") val backTurn: String = "straight",
    val stairs: Boolean = false,
)

@Serializable
data class SchoolMap(
    val name: String,
    val locations: List<SchoolLocation>,
    val connections: List<SchoolConnection>,
) {
    /** Problems that would stop routing from working. An empty list means the map is usable. */
    fun problems(): List<String> {
        val out = mutableListOf<String>()
        val ids = locations.map { it.id }
        ids.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.forEach { out += "Duplicate location id: $it" }
        for (c in connections) {
            if (c.from !in ids) out += "Connection starts at unknown location: ${c.from}"
            if (c.to !in ids) out += "Connection ends at unknown location: ${c.to}"
            if (c.steps <= 0) out += "Connection ${c.from} to ${c.to} needs a positive step count"
        }
        return out
    }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
        fun fromJson(text: String): SchoolMap = json.decodeFromString(serializer(), text)
    }
}

data class RouteStep(
    val from: SchoolLocation,
    val to: SchoolLocation,
    val instruction: String,
    val turn: Turn,
    val steps: Int,
)

data class SchoolRoute(val start: SchoolLocation, val steps: List<RouteStep>) {
    val destination: SchoolLocation get() = steps.lastOrNull()?.to ?: start
    val totalSteps: Int get() = steps.sumOf { it.steps }
}

/** Finds locations by spoken name and the shortest route between two locations. */
class SchoolRouter(private val map: SchoolMap) {

    private data class Edge(val to: String, val step: RouteStep, val stairs: Boolean)

    private val byId = map.locations.associateBy { it.id }
    private val edges: Map<String, List<Edge>> = buildEdges()

    private fun buildEdges(): Map<String, List<Edge>> {
        val out = HashMap<String, MutableList<Edge>>()
        for (c in map.connections) {
            val a = byId[c.from] ?: continue
            val b = byId[c.to] ?: continue
            out.getOrPut(a.id) { mutableListOf() } +=
                Edge(b.id, RouteStep(a, b, c.instruction, parseTurn(c.turn), c.steps), c.stairs)
            val back = c.backInstruction ?: "Go to ${a.name}."
            out.getOrPut(b.id) { mutableListOf() } +=
                Edge(a.id, RouteStep(b, a, back, parseTurn(c.backTurn), c.steps), c.stairs)
        }
        return out
    }

    /** Matches a spoken name such as "the library" or "classroom two oh four". */
    fun findLocation(spoken: String): SchoolLocation? {
        val q = normaliseName(spoken)
        if (q.isEmpty()) return null
        val names = map.locations.map { loc -> loc to (listOf(loc.name) + loc.aliases).map(::normaliseName) }
        names.firstOrNull { (_, n) -> q in n }?.let { return it.first }
        names.firstOrNull { (_, n) -> n.any { it.startsWith(q) || q.startsWith(it) } }?.let { return it.first }
        return names.firstOrNull { (_, n) -> n.any { it.contains(q) || q.contains(it) } }?.first
    }

    /** Shortest route by step count. With [stepFree] the route avoids stairs whenever another way exists. */
    fun route(fromId: String, toId: String, stepFree: Boolean = false): SchoolRoute? {
        val start = byId[fromId] ?: return null
        if (toId !in byId) return null
        if (fromId == toId) return SchoolRoute(start, emptyList())

        val dist = HashMap<String, Int>().apply { put(fromId, 0) }
        val cameBy = HashMap<String, RouteStep>()
        val queue = PriorityQueue<Pair<String, Int>>(compareBy { it.second })
        queue += fromId to 0
        while (queue.isNotEmpty()) {
            val (node, d) = queue.poll()
            if (d > (dist[node] ?: Int.MAX_VALUE)) continue
            if (node == toId) break
            for (e in edges[node].orEmpty()) {
                val cost = d + e.step.steps + if (stepFree && e.stairs) STAIRS_PENALTY else 0
                if (cost < (dist[e.to] ?: Int.MAX_VALUE)) {
                    dist[e.to] = cost
                    cameBy[e.to] = e.step
                    queue += e.to to cost
                }
            }
        }
        if (toId !in cameBy) return null
        val path = ArrayDeque<RouteStep>()
        var at = toId
        while (at != fromId) {
            val step = cameBy.getValue(at)
            path.addFirst(step)
            at = step.from.id
        }
        return SchoolRoute(start, path.toList())
    }

    companion object {
        private const val STAIRS_PENALTY = 100_000

        private val numberWords = mapOf(
            "zero" to "0", "oh" to "0", "o" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4",
            "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
        )

        fun parseTurn(text: String): Turn = when (text.trim().lowercase()) {
            "left" -> Turn.LEFT
            "right" -> Turn.RIGHT
            else -> Turn.STRAIGHT
        }

        /** "The Classroom two oh four" becomes "classroom 204". */
        fun normaliseName(text: String): String {
            val words = text.lowercase().replace(Regex("[^a-z0-9 ]"), " ").split(Regex("\\s+"))
                .filter { it.isNotEmpty() && it !in setOf("the", "a", "an", "my", "room") || it == "room" }
                .map { numberWords[it] ?: it }
            val out = StringBuilder()
            for (w in words) {
                val digit = w.all(Char::isDigit)
                if (out.isNotEmpty() && !(digit && out.last().isDigit())) out.append(' ')
                out.append(w)
            }
            return out.toString().trim()
        }
    }
}

/** Tracks progress along a school route. The user confirms each checkpoint; nothing is detected automatically. */
class SchoolSession(val route: SchoolRoute) {
    var confirmed: Int = 0
        private set

    val arrived: Boolean get() = confirmed >= route.steps.size
    val currentStep: RouteStep? get() = route.steps.getOrNull(confirmed)
    val lastConfirmed: SchoolLocation get() = if (confirmed == 0) route.start else route.steps[confirmed - 1].to

    /** Call when the user says "Next checkpoint". Returns the next step, or null on arrival. */
    fun confirmCheckpoint(): RouteStep? {
        if (!arrived) confirmed++
        return currentStep
    }
}
