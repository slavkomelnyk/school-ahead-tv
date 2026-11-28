package com.stabrise.school.data

import android.content.Context
import com.google.gson.Gson
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** How far a scheduled lesson's video was watched on this TV. */
data class WatchedLesson(
    /** The student's own lesson. */
    val id: Int,
    /** How Today or Calendar listed it; null when watched only from the home or a subject page. */
    val lesson: ScheduledLesson?,
    val position: Float,
    val duration: Float,
    /** The day it was watched to the end; null until then. */
    val finishedOn: String? = null,
    /** When it was last watched; entries older than a week are dropped. */
    val updatedAt: Long = 0
) {
    val finished get() = finishedOn != null

    /** Started and not finished: there is something to continue. */
    val canContinue get() = !finished && position > 0

    val fraction get() = if (finished) 1f else if (duration > 0) (position / duration).coerceIn(0f, 1f) else 0f
}

/** How long a watched position is kept. */
val PROGRESS_LIFETIME = TimeUnit.DAYS.toMillis(7)

/** Watched positions of the profile in use, the last watched first. Kept on this TV only. */
object LessonProgress {
    private const val KEY = "lessons"
    private const val LIMIT = 200

    private var context: Context? = null

    private val prefs
        get() = context?.getSharedPreferences(Auth.historyFile("lesson_progress"), Context.MODE_PRIVATE)

    /** Call before use. */
    fun init(context: Context) {
        this.context = context.applicationContext
    }

    /** What is not older than a week; the rest is deleted. */
    fun all(): List<WatchedLesson> {
        val stored = runCatching {
            Gson().fromJson(prefs?.getString(KEY, null), Array<WatchedLesson>::class.java)?.toList()
        }.getOrNull().orEmpty()
        val now = System.currentTimeMillis()
        val kept = stored
            // Saved before the date and the id were kept: counted from now.
            .map { if (it.updatedAt == 0L) it.copy(updatedAt = now) else it }
            .map { item -> item.lesson?.takeIf { item.id == 0 }?.let { item.copy(id = it.id) } ?: item }
            .filter { now - it.updatedAt < PROGRESS_LIFETIME }
        if (kept != stored) store(kept)
        return kept
    }

    fun get(id: Int): WatchedLesson? = all().find { it.id == id }

    /** [lesson] is how Today or Calendar listed it; the other pages do not know it. */
    fun record(id: Int, position: Float, duration: Float, lesson: ScheduledLesson? = null) {
        val before = get(id)
        val finishedNow = ContinueWatching.isFinished(position, duration)
        val item = WatchedLesson(
            id = id,
            lesson = lesson ?: before?.lesson,
            position = position,
            duration = duration,
            // A finished lesson stays finished when watched again.
            finishedOn = before?.finishedOn ?: LocalDate.now().toString().takeIf { finishedNow },
            updatedAt = System.currentTimeMillis()
        )
        store((listOf(item) + all().filter { it.id != id }).take(LIMIT))
    }

    private fun store(list: List<WatchedLesson>) {
        prefs?.edit()?.putString(KEY, Gson().toJson(list))?.apply()
    }
}

/**
 * One playing of a student's lesson: the engine of every player, whichever page opened it.
 * Saves the position and, for a theory lesson watched to the end, queues its completion.
 */
class LessonPlayback(
    private val id: Int,
    private val theory: Boolean,
    startPosition: Float,
    private val lesson: ScheduledLesson? = null
) {
    private var position = startPosition
    private var duration = 0f
    private var savedPosition = startPosition
    private var finished = false

    /** True when the end has just been reached and there is a completion to send. */
    fun onProgress(position: Float, duration: Float): Boolean {
        if (position < 1f || duration <= 0f) return false
        this.position = position
        this.duration = duration
        val justFinished = !finished && ContinueWatching.isFinished(position, duration)
        if (justFinished) {
            finished = true
            if (theory) Completions.add(id)
        }
        if (justFinished || abs(position - savedPosition) >= 5f) save()
        return justFinished && theory
    }

    /** Also when the player closes. */
    fun save() {
        if (duration <= 0f) return
        savedPosition = position
        LessonProgress.record(id, position, duration, lesson)
    }
}
