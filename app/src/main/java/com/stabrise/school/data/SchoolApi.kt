package com.stabrise.school.data

import android.content.Context
import android.os.Build
import com.stabrise.school.BuildConfig
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

/** Cache-Control value that answers from the disk cache only, however old the entry is. */
const val FROM_CACHE = "only-if-cached, max-stale=2147483647"

const val PAGE_SIZE = 20

private const val BASE_URL = "https://api-school.stabrise.com/"
//private const val BASE_URL = "http://10.0.2.2:8000/"

interface SchoolApiService {
    @GET("api/public/subjects")
    suspend fun getSubjects(@Header("Cache-Control") cache: String? = null): List<Subject>

    @GET("api/public/subjects/{subject_id}/lesson-topics")
    suspend fun getLessonTopics(
        @Path("subject_id") subjectId: Int,
        @Header("Cache-Control") cache: String? = null
    ): List<LessonTopic>

    @GET("api/public/subjects/{subject_id}/lessons-page")
    suspend fun getLessonsPage(
        @Path("subject_id") subjectId: Int,
        @Query("topic_id") topicId: Int? = null,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int = PAGE_SIZE,
        @Query("offset") offset: Int = 0,
        @Header("Cache-Control") cache: String? = null
    ): LessonPageResponse

    @GET("api/preschool/library/index")
    suspend fun getLibraryIndex(@Header("Cache-Control") cache: String? = null): List<LibraryEntry>

    @GET("api/preschool/continents/things/{key}")
    suspend fun getThing(
        @Path("key") key: String,
        @Header("Cache-Control") cache: String? = null
    ): Thing

    @GET("api/public/lessons/{lesson_id}")
    suspend fun getLessonDetails(@Path("lesson_id") lessonId: Int): LessonDetail
}

object NetworkModule {
    /** Sign-in requests, kept apart from the cached client: tokens never reach the disk cache. */
    val auth: AuthApiService by lazy {
        // The website's list of devices names this one by its User-Agent.
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val model = Build.MODEL.filter { it in ' '..'~' }
                chain.proceed(
                    chain.request().newBuilder()
                        .header("User-Agent", "SchoolAheadTV/${BuildConfig.VERSION_NAME} ($model)")
                        .build()
                )
            }
            .build()
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApiService::class.java)
    }

    /** The signed-in user's requests: no disk cache; an expired token is renewed and the request repeated. */
    val student: StudentApiService by lazy {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val account = Auth.account(chain.request().tag(String::class.java) ?: Auth.email)
                chain.proceed(
                    if (account == null) chain.request()
                    else chain.request().newBuilder()
                        // Whose request it is: a late refusal must not touch another profile.
                        .tag(String::class.java, account.email)
                        .header("Authorization", "Bearer ${account.accessToken}")
                        .build()
                )
            }
            .authenticator { _, response ->
                // Once only: a second 401 is final.
                if (response.priorResponse != null) return@authenticator null
                val email = response.request.tag(String::class.java) ?: return@authenticator null
                val rejected = response.request.header("Authorization")?.removePrefix("Bearer ")
                Auth.renew(email, rejected)?.let {
                    response.request.newBuilder().header("Authorization", "Bearer $it").build()
                }
            }
            .build()
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(StudentApiService::class.java)
    }

    private var cacheDir: File? = null

    /** Call before the first request so responses are kept between app starts. */
    fun init(context: Context) {
        cacheDir = File(context.cacheDir, "api")
    }

    val api: SchoolApiService by lazy {
        val client = OkHttpClient.Builder()
            .cache(cacheDir?.let { Cache(it, 10L * 1024 * 1024) })
            .build()
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SchoolApiService::class.java)
    }
}
