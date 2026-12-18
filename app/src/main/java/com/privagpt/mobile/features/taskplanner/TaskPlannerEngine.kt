package com.privagpt.mobile.features.taskplanner

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

enum class EisenhowerQuadrant(val labelAr: String, val badgeAr: String) {
    URGENT_IMPORTANT("🔥 عاجل ومهم — نفّذ الآن", "عاجل ومهم"),
    IMPORTANT("📅 مهم — خطّط له", "مهم"),
    QUICK_DELEGATE("⚡ سريع / تفويض", "سريع"),
    LATER("🗂️ مؤجل / لاحقاً", "لاحقاً")
}

enum class TaskFilter { ALL, ACTIVE, DONE }

@Keep
@Serializable
data class TaskItem(
    val id: String,
    val title: String,
    val quadrant: EisenhowerQuadrant,
    val dueHint: String = "",
    val completed: Boolean = false,
    val createdAtMs: Long
)

/** Pure Kotlin Eisenhower Priority Matrix task parser, filter, and JSON vault codec. */
object TaskPlannerEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun parseQuickTask(
        raw: String,
        nowMs: Long,
        fallbackQuadrant: EisenhowerQuadrant = EisenhowerQuadrant.IMPORTANT
    ): TaskItem? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val low = trimmed.lowercase()

        val due = when {
            low.contains("اليوم") || low.contains("today") -> "اليوم"
            low.contains("بكرة") || low.contains("غداً") || low.contains("غدا") || low.contains("tomorrow") -> "غداً"
            else -> ""
        }
        val quad = when {
            low.contains("!عاجل") || low.contains("عاجل") || low.contains("فوراً") || low.contains("urgent") ->
                EisenhowerQuadrant.URGENT_IMPORTANT
            low.contains("سريع") || low.contains("quick") || low.contains("دقائق") ->
                EisenhowerQuadrant.QUICK_DELEGATE
            low.contains("لاحق") || low.contains("later") ->
                EisenhowerQuadrant.LATER
            low.contains("مهم") || low.contains("important") ->
                EisenhowerQuadrant.IMPORTANT
            else -> fallbackQuadrant
        }
        val cleanTitle = trimmed
            .replace("!عاجل", "", ignoreCase = true)
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .ifBlank { trimmed }

        return TaskItem(
            id = "task_${nowMs}_${cleanTitle.hashCode()}",
            title = cleanTitle,
            quadrant = quad,
            dueHint = due,
            completed = false,
            createdAtMs = nowMs
        )
    }

    fun filterTasks(
        tasks: List<TaskItem>,
        statusFilter: TaskFilter,
        quadrantFilter: EisenhowerQuadrant?
    ): List<TaskItem> = tasks.filter { t ->
        val statusOk = when (statusFilter) {
            TaskFilter.ALL -> true
            TaskFilter.ACTIVE -> !t.completed
            TaskFilter.DONE -> t.completed
        }
        val quadOk = quadrantFilter == null || t.quadrant == quadrantFilter
        statusOk && quadOk
    }.sortedWith(
        compareBy<TaskItem> { it.completed }
            .thenBy { it.quadrant.ordinal }
            .thenByDescending { it.createdAtMs }
    )

    fun completionPercent(tasks: List<TaskItem>): Int {
        if (tasks.isEmpty()) return 0
        val done = tasks.count { it.completed }
        return ((done * 100.0) / tasks.size).roundToInt()
    }

    fun encodeList(tasks: List<TaskItem>): String = json.encodeToString(tasks)

    fun decodeList(raw: String?): List<TaskItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<TaskItem>>(raw) }.getOrDefault(emptyList())
    }
}
