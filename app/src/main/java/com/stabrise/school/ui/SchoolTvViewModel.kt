package com.stabrise.school.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stabrise.school.data.Auth
import com.stabrise.school.data.Completions
import com.stabrise.school.data.ContinueWatching
import com.stabrise.school.data.FROM_CACHE
import com.stabrise.school.data.Lesson
import com.stabrise.school.data.LessonDetail
import com.stabrise.school.data.LessonPlayback
import com.stabrise.school.data.LessonProgress
import com.stabrise.school.data.LessonPageResponse
import com.stabrise.school.data.LessonTopic
import com.stabrise.school.data.NetworkModule
import com.stabrise.school.data.Subject
import com.stabrise.school.data.UnfinishedVideo
import com.stabrise.school.data.WatchStats
import com.stabrise.school.data.youTubeVideoId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The video in the player; [video] holds the position it starts from. */
data class PlayingVideo(val video: UnfinishedVideo)

/** Which lessons a row shows: a whole subject, one of its topics, or a search in it. */
data class RowKey(val subjectId: Int, val topicId: Int? = null, val query: String? = null)

/** The video to focus when a page is shown again. */
data class FocusTarget(val row: RowKey, val lessonId: Int?)

/** One horizontal row of lessons, loaded page by page. */
class LessonRowData {
    /** Null until the first page has arrived. */
    var lessons by mutableStateOf<List<Lesson>?>(null)
    var failed by mutableStateOf(false)
    var count = 0
    var busy = false

    /** Kept here so the row position survives a visit to the player. */
    val listState = LazyListState()
}

class SchoolTvViewModel : ViewModel() {
    var subjects by mutableStateOf<List<Subject>>(emptyList())
        private set

    /** The subjects of the signed-in student's class, listed first. */
    var mySubjectIds by mutableStateOf<Set<Int>>(emptySet())
        private set

    /** Those of them that are not public: read with the student's own requests. */
    private var privateIds = emptySet<Int>()

    /** Lesson id → the student's own lesson, for the assigned lessons of private subjects. */
    private val assigned = mutableMapOf<Int, Int>()

    private var subjectsJob: Job? = null

    var selectedSubject by mutableStateOf<Subject?>(null)
        private set

    /** Topics of the selected subject; null until they have arrived. */
    var topics by mutableStateOf<List<LessonTopic>?>(null)
        private set

    /** Search text within the selected subject; empty means no search. */
    var searchQuery by mutableStateOf("")
        private set

    var playingVideo by mutableStateOf<PlayingVideo?>(null)
        private set

    /** The last video that was not watched to the end, shown in the home header. */
    var continueVideo by mutableStateOf(ContinueWatching.all().firstOrNull())
        private set

    /** The home header takes focus after a video was continued from it. */
    var homeHeaderFocused = true
        private set

    private var progress: UnfinishedVideo? = null
    /** Set while a student's lesson plays. */
    private var playback: LessonPlayback? = null
    private var savedPosition = 0f

    var isLoading by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    /** Short message about a lesson that could not be opened. */
    var notice by mutableStateOf<String?>(null)
        private set

    /** Subject to focus on the home page. */
    var lastSubjectId: Int? = null
        private set

    var homeFocus: FocusTarget? = null
        private set

    var subjectFocus: FocusTarget? = null
        private set

    /** Vertical position of the subject page. */
    var subjectListState = LazyListState()
        private set

    private val rows = mutableMapOf<RowKey, LessonRowData>()
    private var topicsJob: Job? = null
    private var openJob: Job? = null

    init {
        loadSubjects()
        viewModelScope.launch { Completions.send() }
    }

    /** Whose history is shown. */
    private var owner = Auth.email

    /** Another profile: its own unfinished video, and the home page from the top. */
    fun onAccountChanged() {
        if (owner == Auth.email) return
        owner = Auth.email
        openJob?.cancel()
        goHome()
        notice = null
        progress = null
        playback = null
        playingVideo = null
        lastSubjectId = null
        homeFocus = null
        homeHeaderFocused = true
        continueVideo = ContinueWatching.all().firstOrNull()
        // Nothing of the previous profile stays on the screen.
        rows.clear()
        assigned.clear()
        privateIds = emptySet()
        mySubjectIds = emptySet()
        subjects = emptyList()
        loadSubjects()
    }

    fun loadSubjects() {
        subjectsJob?.cancel()
        subjectsJob = viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val mine = async { myClassSubjects() }
            try {
                cachedThenFresh({ NetworkModule.api.getSubjects(it) }) { publish(it, mine.await()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (subjects.isEmpty()) publish(emptyList(), mine.await())
                if (subjects.isEmpty()) errorMessage = e.localizedMessage ?: "Failed to load subjects"
            } finally {
                isLoading = false
            }
        }
    }

    /** Empty when signed out, for a tutor, or without a connection. */
    private suspend fun myClassSubjects(): List<Subject> {
        if (Auth.email == null) return emptyList()
        return try {
            val all = NetworkModule.student.mySubjects()
            val withLessons = NetworkModule.student.mySubjects(hasLessons = true).map { it.id }.toSet()
            // Empty ones last, so they do not push the videos down the page.
            all.sortedBy { it.id !in withLessons }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun publish(public: List<Subject>, mine: List<Subject>) {
        val publicIds = public.map { it.id }.toSet()
        mySubjectIds = mine.map { it.id }.toSet()
        privateIds = mySubjectIds - publicIds
        // A public one of the class keeps the public lessons: all of them, signed in or not.
        subjects = mine + public.filter { it.id !in mySubjectIds }
    }

    private suspend fun lessonsPage(key: RowKey, offset: Int = 0, cache: String? = null): LessonPageResponse {
        if (key.subjectId !in privateIds) {
            return NetworkModule.api.getLessonsPage(
                key.subjectId, key.topicId, key.query, offset = offset, cache = cache
            )
        }
        val page = NetworkModule.student.subjectLessons(
            key.subjectId, key.topicId, "all", query = key.query, offset = offset
        )
        page.items.forEach { lesson -> lesson.studentLessonId?.let { assigned[lesson.id] = it } }
        val subjectIcon = subjects.find { it.id == key.subjectId }?.iconUrl
        return LessonPageResponse(page.items.map { Lesson(it.id, it.title, it.icon ?: subjectIcon) }, page.count)
    }

    /** The lesson's content, and the student's own lesson id when it is assigned to them. */
    private suspend fun lessonDetails(subjectId: Int, lesson: Lesson): Pair<LessonDetail, Int?> {
        val own = assigned[lesson.id] ?: findAssigned(subjectId, lesson)
        // Opening it this way also marks it as started, which completing it requires.
        if (own != null) return NetworkModule.student.lesson(own).lesson to own
        val details = if (subjectId in privateIds) NetworkModule.student.previewLesson(lesson.id)
        else NetworkModule.api.getLessonDetails(lesson.id)
        return details to null
    }

    /** For a class subject that is public: its rows do not say which lessons are assigned. */
    private suspend fun findAssigned(subjectId: Int, lesson: Lesson): Int? {
        if (subjectId !in mySubjectIds || subjectId in privateIds) return null
        return try {
            NetworkModule.student.subjectLessons(subjectId, null, "all", query = lesson.title.take(100), limit = 50)
                .items.find { it.id == lesson.id }?.studentLessonId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    fun selectSubject(subject: Subject) {
        openJob?.cancel()
        selectedSubject = subject
        lastSubjectId = subject.id
        homeHeaderFocused = false
        homeFocus = null
        subjectFocus = null
        subjectListState = LazyListState()
        searchQuery = ""
        topics = null
        notice = null
        loadTopics(subject.id)
    }

    fun goHome() {
        if (selectedSubject == null) return
        openJob?.cancel()
        topicsJob?.cancel()
        selectedSubject = null
        searchQuery = ""
        topics = null
        notice = null
        isLoading = false
        errorMessage = null
    }

    fun search(query: String) {
        if (query.trim() == searchQuery) return
        searchQuery = query.trim()
        subjectFocus = null
        subjectListState = LazyListState()
        notice = null
    }

    fun retry() {
        val subject = selectedSubject
        if (subject == null) loadSubjects() else loadTopics(subject.id)
    }

    fun row(key: RowKey): LessonRowData = rows.getOrPut(key) { LessonRowData() }

    /** Loads the first page of a row once. A failed row can be loaded again. */
    fun loadRow(key: RowKey) {
        val row = row(key)
        if (row.lessons != null || row.busy) return
        row.failed = false
        // No next page until the first one is final.
        row.busy = true
        viewModelScope.launch {
            try {
                val show: suspend (LessonPageResponse) -> Unit = {
                    row.count = it.count
                    row.lessons = it.items
                }
                // The student's own requests are not kept on disk.
                if (key.subjectId in privateIds) show(lessonsPage(key))
                else cachedThenFresh({ lessonsPage(key, cache = it) }, show)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (row.lessons == null) row.failed = true
            } finally {
                row.busy = false
            }
        }
    }

    /** Adds the next page to a row. */
    fun loadMore(key: RowKey) {
        val row = row(key)
        val loaded = row.lessons ?: return
        if (row.busy || loaded.size >= row.count) return
        row.busy = true
        viewModelScope.launch {
            try {
                val page = lessonsPage(key, offset = loaded.size)
                row.count = page.count
                row.lessons = (loaded + page.items).distinctBy { it.id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The row keeps what it has; moving along it asks again.
            } finally {
                row.busy = false
            }
        }
    }

    fun openLesson(lesson: Lesson, key: RowKey) {
        if (selectedSubject == null) {
            lastSubjectId = key.subjectId
            homeHeaderFocused = false
            homeFocus = FocusTarget(key, lesson.id)
        } else {
            subjectFocus = FocusTarget(key, lesson.id)
        }
        notice = null
        openJob?.cancel()
        openJob = viewModelScope.launch {
            try {
                val (details, own) = lessonDetails(key.subjectId, lesson)
                val videoId = details.youTubeVideoId()
                if (videoId == null) {
                    notice = "This lesson has no video"
                } else {
                    // An unfinished video goes on where it stopped.
                    val saved = ContinueWatching.all().find { it.lessonId == lesson.id && it.videoId == videoId }
                    play(
                        UnfinishedVideo(
                            lessonId = lesson.id,
                            subjectId = key.subjectId,
                            videoId = videoId,
                            title = lesson.title,
                            iconUrl = lesson.iconUrl,
                            position = saved?.position ?: 0f,
                            duration = saved?.duration ?: 0f,
                            studentLessonId = own,
                            theory = details.lessonType == "theory"
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = "Could not open the lesson. Check the network and try again."
            }
        }
    }

    fun continueWatching() {
        val video = continueVideo ?: return
        openJob?.cancel()
        notice = null
        homeHeaderFocused = true
        play(video)
    }

    /** Position reported by the player; saved every few seconds and when the player closes. */
    fun onProgress(position: Float, duration: Float) {
        val video = playingVideo?.video ?: return
        if (position < 1f || duration <= 0f) return
        val updated = video.copy(position = position, duration = duration)
        progress = updated
        val finished = ContinueWatching.isFinished(position, duration)
        if (playback?.onProgress(position, duration) == true) viewModelScope.launch { Completions.send() }
        if (finished || abs(position - savedPosition) >= 5f) saveProgress()
    }

    fun closePlayer() {
        saveProgress()
        playback?.save()
        playback = null
        playingVideo = null
    }

    private fun play(video: UnfinishedVideo) {
        WatchStats.add(video.subjectId)
        progress = null
        // An assigned lesson goes on from where it was left on any page, Today and Calendar too.
        val shared = video.studentLessonId?.let(LessonProgress::get)?.takeIf { it.canContinue }
        val start = if (shared != null) video.copy(position = shared.position, duration = shared.duration) else video
        savedPosition = start.position
        playback = start.studentLessonId?.let { LessonPlayback(it, start.theory, start.position) }
        playingVideo = PlayingVideo(start)
    }

    private fun saveProgress() {
        val video = progress ?: return
        savedPosition = video.position
        ContinueWatching.save(video)
        continueVideo = ContinueWatching.all().firstOrNull()
    }

    private fun loadTopics(subjectId: Int) {
        topicsJob?.cancel()
        isLoading = true
        errorMessage = null
        topicsJob = viewModelScope.launch {
            try {
                if (subjectId in privateIds) topics = NetworkModule.student.subjectTopics(subjectId, "all")
                else cachedThenFresh({ NetworkModule.api.getLessonTopics(subjectId, it) }) { topics = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (topics == null) errorMessage = e.localizedMessage ?: "Failed to load topics"
            }
            isLoading = false
        }
    }

    /** Shows the saved answer at once (if there is one), then the one from the server. */
    private suspend fun <T> cachedThenFresh(
        request: suspend (cache: String?) -> T,
        show: suspend (T) -> Unit
    ) {
        try {
            show(request(FROM_CACHE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nothing saved yet.
        }
        show(request(null))
    }
}
