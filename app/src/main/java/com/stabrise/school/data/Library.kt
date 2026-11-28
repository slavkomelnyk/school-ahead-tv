package com.stabrise.school.data

import com.google.gson.annotations.SerializedName
import java.util.Locale

/** The language of the library's texts: the device's when the library has it. */
val contentLanguage: String
    get() = Locale.getDefault().language.takeIf { it == "uk" || it == "pl" } ?: "en"

private fun localized(uk: String?, pl: String?, en: String?): String {
    val own = when (contentLanguage) {
        "uk" -> uk
        "pl" -> pl
        else -> en
    }
    return listOf(own, uk, en, pl).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
}

/** One line of the library's index. */
data class LibraryEntry(
    val id: String,
    val category: String,
    @SerializedName("name_uk") val nameUk: String?,
    @SerializedName("name_pl") val namePl: String?,
    @SerializedName("name_en") val nameEn: String?,
    @SerializedName("image_url") val imageUrl: String?,
    @SerializedName("has_videos") val hasVideos: Boolean,
    /** The name in further languages. */
    val labels: Map<String, String>?
) {
    val name get() = localized(nameUk, namePl, nameEn)

    fun matches(query: String): Boolean =
        (listOf(nameUk, namePl, nameEn) + labels?.values.orEmpty())
            .any { it?.contains(query, ignoreCase = true) == true }
}

data class ThingVideo(val youTubeId: String, val title: String, val kind: String?, val language: String?)

data class Thing(
    val id: String,
    val category: String,
    @SerializedName("name_uk") val nameUk: String?,
    @SerializedName("name_pl") val namePl: String?,
    @SerializedName("name_en") val nameEn: String?,
    @SerializedName("fact_uk") val factUk: String?,
    @SerializedName("fact_pl") val factPl: String?,
    @SerializedName("fact_en") val factEn: String?,
    @SerializedName("image_url") val imageUrl: String?,
    val videos: List<String>?,
    val songs: List<String>?,
    val drawings: List<String>?,
    @SerializedName("tale_videos") val taleVideos: List<String>?,
    @SerializedName("recipe_videos") val recipeVideos: List<String>?,
    @SerializedName("video_names") val videoNames: Map<String, String>?,
    @SerializedName("video_languages") val videoLanguages: Map<String, String>?
) {
    val name get() = localized(nameUk, namePl, nameEn)

    /** The encyclopedia text (Markdown). */
    val about get() = localized(factUk, factPl, factEn)

    /** The YouTube videos: the device's language first, then those without one, then the rest. */
    fun youTubeVideos(): List<ThingVideo> = videos.orEmpty()
        .sortedBy { link ->
            when (videoLanguages?.get(link)) {
                contentLanguage -> 0
                null, "" -> 1
                else -> 2
            }
        }
        .mapNotNull { link ->
            val id = youTubeId(link) ?: return@mapNotNull null
            ThingVideo(
                youTubeId = id,
                title = videoNames?.get(link)?.takeIf(String::isNotBlank) ?: name,
                kind = when (link) {
                    in songs.orEmpty() -> "Song"
                    in drawings.orEmpty() -> "Drawing"
                    in taleVideos.orEmpty() -> "Tale"
                    in recipeVideos.orEmpty() -> "Recipe"
                    else -> null
                },
                language = videoLanguages?.get(link)?.takeIf(String::isNotBlank)
            )
        }
}

data class LibraryCategory(val key: String, val title: String, val emoji: String)

/** The website's categories of things, in its order. */
val libraryCategories = listOf(
    LibraryCategory("animals", "Animals", "🐾"),
    LibraryCategory("plants", "Plants", "🌿"),
    LibraryCategory("food", "Food", "🍎"),
    LibraryCategory("architecture", "Architecture", "🏛️"),
    LibraryCategory("culture", "Culture", "🎭"),
    LibraryCategory("inventions", "Inventions", "💡"),
    LibraryCategory("nature", "Nature", "🌲"),
    LibraryCategory("tales", "Folk tales", "📖"),
    LibraryCategory("home", "Home & kitchen", "🏠"),
    LibraryCategory("transport", "Transport", "🚗"),
    LibraryCategory("clothes", "Clothes & shoes", "👕"),
    LibraryCategory("toys", "Toys & sport", "🧸"),
    LibraryCategory("people", "People & family", "👨‍👩‍👧"),
    LibraryCategory("space", "Space", "🚀"),
    LibraryCategory("places", "Places in town", "🏙️"),
    LibraryCategory("weather", "Weather & seasons", "☀️"),
    LibraryCategory("tools", "Tools", "🔧"),
    LibraryCategory("school", "School & crafts", "🎒"),
    LibraryCategory("verbs", "Verbs", "🏃"),
    LibraryCategory("colors", "Colours", "🎨"),
    LibraryCategory("shapes", "Shapes", "🔷"),
    LibraryCategory("body", "Body", "🖐️"),
    LibraryCategory("emotions", "Emotions", "😊"),
    LibraryCategory("adjectives", "Adjectives", "📏"),
    LibraryCategory("other", "Other", "⭐")
)
