package com.stabrise.school.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

/**
 * Theory lessons watched to the end, kept until the server has completed them, so one
 * finished without a connection is not lost.
 */
object Completions {
    private const val KEY = "pending"

    private var context: Context? = null

    private val prefs
        get() = context?.getSharedPreferences(Auth.historyFile("completions"), Context.MODE_PRIVATE)

    /** Call before use. */
    fun init(context: Context) {
        this.context = context.applicationContext
    }

    private fun pending(): Set<String> = prefs?.getStringSet(KEY, null).orEmpty()

    fun isPending(studentLessonId: Int) = studentLessonId.toString() in pending()

    fun add(studentLessonId: Int) {
        prefs?.edit()?.putStringSet(KEY, pending() + studentLessonId.toString())?.apply()
    }

    suspend fun send() {
        if (Auth.email == null) return
        for (id in pending()) {
            val settled = try {
                NetworkModule.student.confirmUnderstanding(id.toInt())
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                // Removed, or completed already.
                e.code() == 404 || e.code() == 409
            } catch (e: Exception) {
                false
            }
            if (settled) prefs?.edit()?.putStringSet(KEY, pending() - id)?.apply()
        }
    }
}
