package com.stabrise.school.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson

/** A video that was started and not watched to the end. */
data class UnfinishedVideo(
    val lessonId: Int,
    val subjectId: Int,
    val videoId: String,
    val title: String,
    val iconUrl: String?,
    val position: Float = 0f,
    val duration: Float = 0f,
    /** The student's own lesson, when it is assigned to them. */
    val studentLessonId: Int? = null,
    /** A theory lesson: watching it to the end completes it. */
    val theory: Boolean = false,
    /** When it was last watched; entries older than a week are dropped. */
    val updatedAt: Long = 0
)

/** Unfinished videos saved on this device, the last watched first. */
object ContinueWatching {
    private const val KEY = "videos"
    private const val LIMIT = 20

    /** A video watched this far counts as fully watched. */
    private const val FINISHED_AT = 0.95f

    private var context: Context? = null

    /** Each profile has its own file. */
    private val prefs: SharedPreferences?
        get() = context?.getSharedPreferences(Auth.historyFile("continue_watching"), Context.MODE_PRIVATE)

    /** Call before use. */
    fun init(context: Context) {
        this.context = context.applicationContext
    }

    /** What is not older than a week; the rest is deleted. */
    fun all(): List<UnfinishedVideo> {
        val stored = runCatching {
            Gson().fromJson(prefs?.getString(KEY, null), Array<UnfinishedVideo>::class.java)?.toList()
        }.getOrNull().orEmpty()
        val now = System.currentTimeMillis()
        val kept = stored
            .map { if (it.updatedAt == 0L) it.copy(updatedAt = now) else it }
            .filter { now - it.updatedAt < PROGRESS_LIFETIME }
        if (kept != stored) prefs?.edit()?.putString(KEY, Gson().toJson(kept))?.apply()
        return kept
    }

    fun isFinished(position: Float, duration: Float) =
        duration > 0 && position >= duration * FINISHED_AT

    /** Keeps the position of a video, or forgets the video once it is fully watched. */
    fun save(video: UnfinishedVideo) {
        val others = all().filter { it.lessonId != video.lessonId }
        val list = if (isFinished(video.position, video.duration)) others
        else (listOf(video.copy(updatedAt = System.currentTimeMillis())) + others).take(LIMIT)
        prefs?.edit()?.putString(KEY, Gson().toJson(list))?.apply()
    }
}
