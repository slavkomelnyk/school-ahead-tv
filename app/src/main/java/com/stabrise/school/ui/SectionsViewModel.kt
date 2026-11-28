package com.stabrise.school.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stabrise.school.data.Auth
import com.stabrise.school.data.Completions
import com.stabrise.school.data.LessonPlayback
import com.stabrise.school.data.LessonProgress
import com.stabrise.school.data.WatchedLesson
import com.stabrise.school.data.FROM_CACHE
import com.stabrise.school.data.LibraryEntry
import com.stabrise.school.data.NetworkModule
import com.stabrise.school.data.ScheduledLesson
import com.stabrise.school.data.Thing
import com.stabrise.school.data.Today
import com.stabrise.school.data.youTubeVideoId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class Section { HOME, TODAY, CALENDAR, LIBRARY, ACCOUNT }

/** A video of a schedule or library page; unlike the subjects' ones it is not kept in "Continue watching". */
data class SectionVideo(
    val youTubeId: String,
    val title: String,
    val startSeconds: Int = 0,
    /** Set for a student's lesson: saves its position and completes it. */
    val playback: LessonPlayback? = null
)

private fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/**
 * Today, calendar and library. It is all kept here because the player replaces the whole
 * screen: coming back, a page has to be as it was left.
 */
class SectionsViewModel : ViewModel() {
    var section by mutableStateOf(Section.HOME)

    var video by mutableStateOf<SectionVideo?>(null)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    // Schedule

    /** Whose schedule is held. */
    private var owner: String? = null

    var today by mutableStateOf<Today?>(null)
        private set

    var todayError by mutableStateOf<String?>(null)
        private set

    var weekStart by mutableStateOf(LocalDate.now().monday())
        private set

    var selectedDay by mutableStateOf(LocalDate.now())

    /** The lessons of the week from [weekStart]; null until they have arrived. */
    var week by mutableStateOf<List<ScheduledLesson>?>(null)
        private set

    var weekError by mutableStateOf<String?>(null)
        private set

    /** Watched positions by lesson, the last watched first. */
    var progress by mutableStateOf<Map<Int, WatchedLesson>>(emptyMap())
        private set

    private fun readProgress() {
        progress = LessonProgress.all().associateBy { it.id }
    }

    /** The lesson to focus after its video. */
    var lastLessonId: Int? = null
        private set

    private var todayJob: Job? = null
    private var weekJob: Job? = null
    private var openJob: Job? = null

    // Library

    var library by mutableStateOf<List<LibraryEntry>?>(null)
        private set

    var libraryError by mutableStateOf<String?>(null)
        private set

    var category by mutableStateOf<String?>(null)
        private set

    var thingId by mutableStateOf<String?>(null)
        private set

    var thing by mutableStateOf<Thing?>(null)
        private set

    var thingError by mutableStateOf<String?>(null)
        private set

    var lastCategory: String? = null
        private set

    var lastThingId: String? = null
        private set

    var lastVideoId: String? = null
        private set

    val categoryGrid = LazyGridState()
    var thingGrid = LazyGridState()
        private set
    var thingPage = LazyListState()
        private set

    private var thingJob: Job? = null

    // Library search

    /** Searches the whole library, or the open category. */
    var librarySearch by mutableStateOf("")
        private set

    fun searchLibrary(query: String) {
        if (query.trim() == librarySearch) return
        librarySearch = query.trim()
        lastThingId = null
        thingGrid = LazyGridState()
    }

    fun open(section: Section) {
        openJob?.cancel()
        notice = null
        // From the menu a section starts at its first page.
        if (section == Section.LIBRARY) {
            category = null
            librarySearch = ""
            closeThing()
        }
        this.section = section
    }

    /** Drops what belongs to the previous profile, including requests still on their way. */
    fun onAccountChanged() {
        if (owner == Auth.email) return
        owner = Auth.email
        todayJob?.cancel()
        weekJob?.cancel()
        openJob?.cancel()
        video = null
        progress = emptyMap()
        notice = null
        today = null
        week = null
        lastLessonId = null
        weekStart = LocalDate.now().monday()
        selectedDay = LocalDate.now()
    }

    fun loadToday() {
        onAccountChanged()
        todayJob?.cancel()
        todayError = null
        readProgress()
        todayJob = viewModelScope.launch {
            try {
                Completions.send()
                today = NetworkModule.student.today(LocalDate.now().toString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                todayError = scheduleError(e)
            }
        }
    }

    fun loadWeek() {
        onAccountChanged()
        weekJob?.cancel()
        weekError = null
        val start = weekStart
        readProgress()
        weekJob = viewModelScope.launch {
            try {
                Completions.send()
                week = NetworkModule.student.week(start.toString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                weekError = scheduleError(e)
            }
        }
    }

    fun moveWeek(weeks: Long) {
        weekStart = weekStart.plusWeeks(weeks)
        selectedDay = selectedDay.plusWeeks(weeks)
        week = null
        loadWeek()
    }

    private fun scheduleError(e: Exception) = when ((e as? HttpException)?.code()) {
        403 -> "Lessons are shown for student accounts only"
        401 -> "Sign in again to see the lessons"
        else -> "Could not load the lessons. Check the network."
    }

    fun openLesson(lesson: ScheduledLesson) {
        lastLessonId = lesson.id
        notice = null
        openJob?.cancel()
        openJob = viewModelScope.launch {
            try {
                val details = NetworkModule.student.lesson(lesson.id).lesson
                val videoId = details.youTubeVideoId()
                if (videoId == null) {
                    notice = "This lesson has no video"
                } else {
                    // An unfinished video goes on where it stopped.
                    val from = progress[lesson.id]?.takeIf { it.canContinue }?.position ?: 0f
                    val playback = LessonPlayback(lesson.id, details.lessonType == "theory", from, lesson)
                    video = SectionVideo(videoId, lesson.title, from.toInt(), playback)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = "Could not open the lesson. Check the network and try again."
            }
        }
    }

    fun loadLibrary() {
        if (library != null) return
        libraryError = null
        viewModelScope.launch {
            // The saved list at once, then the one from the server.
            try {
                library = NetworkModule.api.getLibraryIndex(FROM_CACHE).filter { it.hasVideos }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing saved yet.
            }
            try {
                library = NetworkModule.api.getLibraryIndex().filter { it.hasVideos }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (library == null) libraryError = "Could not load the library. Check the network."
            }
        }
    }

    fun openCategory(key: String) {
        librarySearch = ""
        if (key != lastCategory) {
            thingGrid = LazyGridState()
            lastThingId = null
        }
        lastCategory = key
        category = key
    }

    fun openThing(id: String) {
        lastThingId = id
        lastVideoId = null
        thingPage = LazyListState()
        thingId = id
        loadThing()
    }

    fun loadThing() {
        val id = thingId ?: return
        thingJob?.cancel()
        thing = null
        thingError = null
        thingJob = viewModelScope.launch {
            try {
                try {
                    thing = NetworkModule.api.getThing(id, FROM_CACHE)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Nothing saved yet.
                }
                thing = NetworkModule.api.getThing(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (thing == null) thingError = "Could not load this page. Check the network."
            }
        }
    }

    private fun closeThing() {
        thingJob?.cancel()
        thingId = null
        thing = null
    }

    /** One step back inside the section, and from its first page to Home. */
    fun back() {
        when {
            section == Section.LIBRARY && thingId != null -> closeThing()
            section == Section.LIBRARY && librarySearch.isNotEmpty() -> searchLibrary("")
            section == Section.LIBRARY && category != null -> category = null
            else -> open(Section.HOME)
        }
    }

    fun play(video: SectionVideo) {
        lastVideoId = video.youTubeId
        this.video = video
    }

    /** Position reported by the player. */
    fun onProgress(position: Float, duration: Float) {
        if (video?.playback?.onProgress(position, duration) != true) return
        viewModelScope.launch {
            Completions.send()
            // The page may have been loaded again before the server knew.
            if (video == null) reloadSchedule()
        }
    }

    fun closePlayer() {
        video?.playback?.save()
        readProgress()
        video = null
    }

    private fun reloadSchedule() {
        if (section == Section.TODAY) loadToday()
        if (section == Section.CALENDAR) loadWeek()
    }
}
