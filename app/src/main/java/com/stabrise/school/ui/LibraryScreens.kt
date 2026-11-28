@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.stabrise.school.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.stabrise.school.SearchBar
import com.stabrise.school.data.LibraryCategory
import com.stabrise.school.data.LibraryEntry
import com.stabrise.school.data.Thing
import com.stabrise.school.data.libraryCategories
import kotlinx.coroutines.launch

/** Categories, then the things of one, then the page of a thing. Only things with videos are listed. */
@Composable
fun LibraryScreen(model: SectionsViewModel) {
    LaunchedEffect(Unit) { model.loadLibrary() }

    val library = model.library
    val error = model.libraryError
    val category = libraryCategories.find { it.key == model.category }
    when {
        model.thingId != null -> ThingPage(model)
        library == null && error != null -> StatusPane(error, "Retry") { model.loadLibrary() }
        library == null -> StatusPane("Loading...", "Reload") { model.loadLibrary() }
        library.isEmpty() -> StatusPane("The library has no videos yet", "Back") { model.back() }
        category == null && model.librarySearch.isEmpty() -> Categories(model)
        else -> Things(model, category)
    }
}

@Composable
private fun Categories(model: SectionsViewModel) {
    val counts = remember(model.library) { model.library.orEmpty().groupingBy { it.category }.eachCount() }
    val categories = libraryCategories.filter { (counts[it.key] ?: 0) > 0 }
    val focused = remember { mutableStateOf(false) }
    val focusKey = categories.find { it.key == model.lastCategory }?.key ?: categories.firstOrNull()?.key

    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 20.dp)) {
        Text("Library", style = MaterialTheme.typography.headlineSmall)
        LibrarySearch(model, "Search the library")
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            state = model.categoryGrid,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp, end = 24.dp)
        ) {
            items(categories, key = { it.key }) { category ->
                Card(
                    onClick = { model.openCategory(category.key) },
                    modifier = Modifier.firstFocus(category.key == focusKey, focused)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(category.emoji, style = MaterialTheme.typography.displaySmall)
                        Text(category.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text("${counts[category.key]}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySearch(model: SectionsViewModel, placeholder: String) {
    val clearFocus = remember { FocusRequester() }
    Box(Modifier.padding(top = 12.dp).width(420.dp)) {
        SearchBar(
            subjectId = null,
            query = model.librarySearch,
            clearFocusRequester = clearFocus,
            placeholder = placeholder,
            onSearch = { model.searchLibrary(it) }
        )
    }
}

/** The things of a category, or those found by the search (in it, or in the whole library). */
@Composable
private fun Things(model: SectionsViewModel, category: LibraryCategory?) {
    val query = model.librarySearch
    val things: List<LibraryEntry> = remember(model.library, category?.key, query) {
        model.library.orEmpty()
            .filter { (category == null || it.category == category.key) && (query.isEmpty() || it.matches(query)) }
            .sortedBy { it.name.lowercase() }
    }

    Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 20.dp)) {
        Text(
            if (category == null) "Library" else "${category.emoji} ${category.title}",
            style = MaterialTheme.typography.headlineSmall
        )
        LibrarySearch(model, if (category == null) "Search the library" else "Search in ${category.title}")
        if (things.isEmpty()) {
            // Something has to take the focus, or the remote does nothing.
            key(query) {
                val focused = remember { mutableStateOf(false) }
                Text("Nothing found", modifier = Modifier.padding(vertical = 16.dp))
                androidx.tv.material3.Button(
                    onClick = { model.searchLibrary("") },
                    modifier = Modifier.firstFocus(true, focused)
                ) { Text("Show all") }
            }
        }
        // New results are a new grid: its first card takes the focus.
        else key(query) {
            val focused = remember { mutableStateOf(false) }
            val focusId = things.find { it.id == model.lastThingId }?.id ?: things.first().id
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                state = model.thingGrid,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp, start = 4.dp, end = 24.dp)
            ) {
                items(things, key = { it.id }) { thing ->
                    PictureCard(
                        imageUrl = thing.imageUrl,
                        title = thing.name,
                        ratio = 1f,
                        scale = ContentScale.Fit,
                        onClick = { model.openThing(thing.id) },
                        modifier = Modifier.fillMaxWidth().firstFocus(thing.id == focusId, focused)
                    )
                }
            }
        }
    }
}

/** The paragraphs of a Markdown text as plain text; true marks a heading. */
private fun paragraphs(markdown: String): List<Pair<String, Boolean>> = markdown.lines()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("```") && it.any(Char::isLetterOrDigit) }
    .map { line ->
        val heading = line.startsWith("#")
        val text = line.trimStart('#', '>', ' ')
            .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), "")
            .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
            .replace(Regex("""^[-*+] """), "• ")
            .replace("**", "")
            .replace("__", "")
            .replace("*", "")
        text to heading
    }

@Composable
private fun ThingPage(model: SectionsViewModel) {
    val thing = model.thing
    val error = model.thingError
    when {
        thing != null -> ThingContent(model, thing)
        error != null -> StatusPane(error, "Retry") { model.loadThing() }
        else -> StatusPane("Loading...", "Back") { model.back() }
    }
}

@Composable
private fun ThingContent(model: SectionsViewModel, thing: Thing) {
    val videos = remember(thing) { thing.youTubeVideos() }
    val about = remember(thing) { paragraphs(thing.about) }
    val focused = remember { mutableStateOf(false) }
    val focusIndex = videos.indexOfFirst { it.youTubeId == model.lastVideoId }.coerceAtLeast(0)
    val scope = rememberCoroutineScope()
    val videoRow = rememberLazyListState(focusIndex)

    LazyColumn(
        state = model.thingPage,
        modifier = Modifier.fillMaxSize().padding(start = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp, end = 32.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                AsyncImage(
                    model = thing.imageUrl?.takeIf(String::isNotBlank),
                    contentDescription = thing.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(140.dp).clip(RoundedCornerShape(12.dp))
                )
                Text(thing.name, style = MaterialTheme.typography.headlineMedium)
            }
        }
        item {
            Text("Videos", style = MaterialTheme.typography.titleMedium)
            if (videos.isEmpty()) Text("No videos", style = MaterialTheme.typography.bodyMedium)
            LazyRow(
                state = videoRow,
                // Back up on the videos, the picture and name come into view again.
                modifier = Modifier.onFocusChanged {
                    if (it.hasFocus) scope.launch { model.thingPage.animateScrollToItem(0) }
                },
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(12.dp)
            ) {
                itemsIndexed(videos) { index, video ->
                    Box(Modifier.width(220.dp)) {
                        PictureCard(
                            imageUrl = "https://i.ytimg.com/vi/${video.youTubeId}/mqdefault.jpg",
                            title = video.title,
                            detail = listOfNotNull(video.kind, video.language?.uppercase()).joinToString(" · "),
                            onClick = { model.play(SectionVideo(video.youTubeId, video.title)) },
                            modifier = Modifier.fillMaxWidth().firstFocus(index == focusIndex, focused)
                        )
                    }
                }
            }
        }
        if (about.isNotEmpty()) {
            item { Text("About", style = MaterialTheme.typography.titleMedium) }
            // Each paragraph takes the focus, which is how a remote scrolls a text.
            itemsIndexed(about) { index, (text, heading) ->
                var active by remember { mutableStateOf(false) }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .fillMaxWidth()
                        .firstFocus(videos.isEmpty() && index == 0, focused)
                        .onFocusChanged { active = it.isFocused }
                        .background(
                            if (active) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                            RoundedCornerShape(8.dp)
                        )
                        .focusable()
                        .padding(8.dp)
                )
            }
        }
    }
}
