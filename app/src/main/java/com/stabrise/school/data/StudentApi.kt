package com.stabrise.school.data

import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag

data class User(
    val email: String,
    @SerializedName("first_name") val firstName: String?,
    @SerializedName("last_name") val lastName: String?
)

data class Me(val user: User)

/** A lesson on a day of the student's schedule. */
data class ScheduledLesson(
    val id: Int,
    @SerializedName("lesson_title") val title: String,
    @SerializedName("subject_name") val subjectName: String,
    /** Null in positions saved by an earlier version. */
    @SerializedName("lesson_type") val lessonType: String?,
    val status: String,
    @SerializedName("scheduled_date") val date: String,
    @SerializedName("scheduled_time") val time: String?,
    @SerializedName("lesson_icon") val lessonIcon: String?,
    @SerializedName("subject_icon") val subjectIcon: String?
)

data class Today(val today: List<ScheduledLesson>, val backlog: List<ScheduledLesson>)

data class StudentLesson(val lesson: LessonDetail)

data class Understanding(val understood: Boolean = true)

/** A lesson of a subject; [studentLessonId] is set when it is assigned to the student. */
data class SubjectLesson(
    val id: Int,
    val title: String,
    val icon: String?,
    val status: String?,
    @SerializedName("student_lesson_id") val studentLessonId: Int?
)

data class SubjectLessonPage(val items: List<SubjectLesson>, val count: Int)

/** The signed-in user's own data: every request carries the access token. */
interface StudentApiService {
    @GET("api/auth/me")
    suspend fun me(): Me

    /** [me] for any account of this TV, not only the one in use. */
    @GET("api/auth/me")
    suspend fun meAs(@Tag email: String): Me

    @GET("api/schedule/today")
    suspend fun today(@Query("date") date: String): Today

    @GET("api/schedule/calendar")
    suspend fun week(@Query("week_start") weekStart: String): List<ScheduledLesson>

    /** Also marks the lesson as started, as opening it on the website does. */
    @GET("api/student-lessons/{id}")
    suspend fun lesson(@Path("id") id: Int): StudentLesson

    /** As "I understood" on the website: completes the lesson. For a TV, theory lessons only. */
    @POST("api/student-lessons/{id}/confirm-understanding")
    suspend fun confirmUnderstanding(@Path("id") id: Int, @Body body: Understanding = Understanding())

    /** The subjects of the student's class; with [hasLessons] only those that have any. */
    @GET("api/academics/my-subjects")
    suspend fun mySubjects(@Query("has_lessons") hasLessons: Boolean = false): List<Subject>

    /** [filter] "all": the assigned lessons, and the others when the student may open any. */
    @GET("api/student-lessons/subjects/{id}/lesson-topics")
    suspend fun subjectTopics(@Path("id") subjectId: Int, @Query("filter") filter: String): List<LessonTopic>

    @GET("api/student-lessons/subjects/{id}/lessons-page")
    suspend fun subjectLessons(
        @Path("id") subjectId: Int,
        @Query("topic_id") topicId: Int?,
        @Query("filter") filter: String,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int = PAGE_SIZE,
        @Query("offset") offset: Int = 0
    ): SubjectLessonPage

    /** A lesson not assigned to the student; refused unless they may open any lesson. */
    @GET("api/student-lessons/lessons/{id}/preview")
    suspend fun previewLesson(@Path("id") lessonId: Int): LessonDetail
}
