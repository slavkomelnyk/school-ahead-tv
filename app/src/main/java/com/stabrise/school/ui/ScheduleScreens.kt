@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.stabrise.school.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.stabrise.school.data.Auth
import com.stabrise.school.data.Completions
import com.stabrise.school.data.LessonProgress
import com.stabrise.school.data.WatchedLesson
import com.stabrise.school.data.ScheduledLesson
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val dayTitle = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private val dayName = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** What a lesson's status is called and its colour. */
@Composable
private fun statusChip(status: String): Pair<String, Color> = when (status) {
    "completed" -> "✓ Done" to Color(0xFF2E7D32)
    "in_progress" -> "Started" to MaterialTheme.colorScheme.primary
    "need_help" -> "Needs help" to Color(0xFFC62828)
    "pending_review" -> "In review" to Color(0xFF1565C0)
    "revision_required" -> "To revise" to Color(0xFFEF6C00)
    else -> "To do" to Color(0xFF616161)
}

/** Not done on a day that is over, by what the server says. */
private fun ScheduledLesson.isOverdue() =
    status != "completed" && status != "pending_review" && LocalDate.parse(date) < LocalDate.now()

private fun time(seconds: Float): String {
    val total = seconds.toInt()
    val hours = total / 3600
    val rest = "%02d:%02d".format(total / 60 % 60, total % 60)
    return if (hours > 0) "$hours:$rest" else rest
}

/** The lesson watched last that was left in the middle. */
@Composable
private fun ContinueButton(model: SectionsViewModel, shown: List<ScheduledLesson>) {
    val done = shown.filter { it.status == "completed" }.map { it.id }.toSet()
    // The store keeps the order of watching.
    val order = remember(model.progress) { LessonProgress.all().map { it.id } }
    // One watched only from the home page is offered when the page lists it.
    val (last, lesson) = order.firstNotNullOfOrNull { id ->
        val item = model.progress[id]?.takeIf { it.canContinue && id !in done } ?: return@firstNotNullOfOrNull null
        val lesson = shown.find { it.id == id } ?: item.lesson ?: return@firstNotNullOfOrNull null
        item to lesson
    } ?: return
    Button(onClick = { model.openLesson(lesson) }) {
        Text(
            text = "▶ Continue ${time(last.position)} · ${lesson.title}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 300.dp)
        )
    }
}

/** Red enough to be seen, light enough for the card's text in both themes. */
@Composable
private fun overdueBackground() = if (isSystemInDarkTheme()) Color(0xFF5C1A1A) else Color(0xFFFFCDD2)

@Composable
private fun PageHeader(title: String, notice: String?, action: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            action()
            Spacer(Modifier.width(16.dp))
            Text(
                text = Auth.displayName.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(end = 32.dp)
            )
        }
        if (notice != null) {
            Text(text = notice, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** How many of the lessons are done, as a bar. */
@Composable
private fun DayProgress(lessons: List<ScheduledLesson>, modifier: Modifier = Modifier) {
    if (lessons.isEmpty()) return
    val done = lessons.count { it.status == "completed" }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier
                .width(220.dp)
                .height(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(done.toFloat() / lessons.size)
                    .background(Color(0xFF2E7D32))
            )
        }
        Text("$done of ${lessons.size} done", style = MaterialTheme.typography.titleSmall)
    }
}

/** One lesson across the page: picture, subject and title, status. Readable from a sofa. */
@Composable
private fun LessonLine(
    lesson: ScheduledLesson,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    date: String? = null,
    watched: WatchedLesson? = null
) {
    // Done: completed on the server, or watched to the end with the completion still on its way.
    val done = lesson.status == "completed" || Completions.isPending(lesson.id)
    val overdue = !done && lesson.isOverdue()
    // Every done lesson has a full line, also one finished on the website or elsewhere.
    val line = if (done) 1f else watched?.fraction
    val (status, colour) = when {
        done -> statusChip("completed")
        watched?.canContinue == true -> "▶ Continue ${time(watched.position)}" to MaterialTheme.colorScheme.primary
        overdue -> "Not finished" to Color(0xFFC62828)
        else -> statusChip(lesson.status)
    }
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        scale = CardDefaults.scale(focusedScale = 1.02f),
        shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
        colors = if (overdue) {
            CardDefaults.colors(containerColor = overdueBackground(), focusedContainerColor = overdueBackground())
        } else CardDefaults.colors(),
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface),
                shape = RoundedCornerShape(12.dp)
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier
                    .width(112.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                AsyncImage(
                    model = lesson.lessonIcon ?: lesson.subjectIcon,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // How much of the video has been watched.
                if (line != null) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(line)
                            .height(4.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = listOfNotNull(date, lesson.time?.take(5), lesson.subjectName).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (overdue) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = lesson.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = status,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.background(colour, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun SignInRequired(model: SectionsViewModel) {
    StatusPane("Sign in to see your lessons", "Sign in") { model.open(Section.ACCOUNT) }
}

@Composable
fun TodayScreen(model: SectionsViewModel) {
    val email = Auth.email ?: return SignInRequired(model)
    LaunchedEffect(email) { model.loadToday() }

    val data = model.today
    val error = model.todayError
    // Of previous days only what is still to be done, also not what has a completion on its way.
    val earlier = data?.backlog.orEmpty().filter { it.status != "completed" && !Completions.isPending(it.id) }
    when {
        data == null && error != null -> StatusPane(error, "Retry") { model.loadToday() }
        data == null -> StatusPane("Loading...", "Reload") { model.loadToday() }
        data.today.isEmpty() && earlier.isEmpty() ->
            StatusPane("No lessons for today", "Reload") { model.loadToday() }
        else -> {
            val focused = remember { mutableStateOf(false) }
            val all = data.today + earlier
            // Back from a video: its lesson. Otherwise the first one still to do.
            val focusId = all.find { it.id == model.lastLessonId }?.id
                ?: all.find { it.status != "completed" }?.id
                ?: all.first().id
            // The header and the section titles come before the lessons in the list.
            val position = all.indexOfFirst { it.id == focusId }
            val state = rememberLazyListState(if (position < 3) 0 else position)
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().padding(start = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 20.dp, bottom = 32.dp, end = 32.dp)
            ) {
                item {
                    PageHeader(LocalDate.now().format(dayTitle), model.notice ?: error) {
                        ContinueButton(model, all)
                    }
                }
                item { DayProgress(data.today, Modifier.padding(bottom = 4.dp)) }
                if (data.today.isEmpty()) {
                    item { Text("Nothing planned for today", style = MaterialTheme.typography.titleMedium) }
                }
                items(data.today, key = { it.id }) { lesson ->
                    LessonLine(
                        lesson = lesson,
                        onClick = { model.openLesson(lesson) },
                        modifier = Modifier.firstFocus(lesson.id == focusId, focused),
                        watched = model.progress[lesson.id]
                    )
                }
                if (earlier.isNotEmpty()) {
                    item {
                        Text(
                            "Not finished from previous days (${earlier.size})",
                            color = Color(0xFFD32F2F),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(earlier, key = { it.id }) { lesson ->
                        LessonLine(
                            lesson = lesson,
                            watched = model.progress[lesson.id],
                            date = LocalDate.parse(lesson.date).format(shortDate),
                            onClick = { model.openLesson(lesson) },
                            modifier = Modifier.firstFocus(lesson.id == focusId, focused)
                        )
                    }
                }
            }
        }
    }
}

/** The week's days on the left, the lessons of the chosen one on the right. */
@Composable
fun CalendarScreen(model: SectionsViewModel) {
    val email = Auth.email ?: return SignInRequired(model)
    LaunchedEffect(email) { model.loadWeek() }

    val week = model.week
    val error = model.weekError
    val start = model.weekStart
    val selected = model.selectedDay
    val dayLessons = week?.filter { it.date == selected.toString() }.orEmpty()
    val focused = remember { mutableStateOf(false) }
    // Back from a video the focus returns to its lesson, otherwise it starts on the day.
    // Decided once, so the target does not move while the days are browsed.
    val initialDay = remember { selected }
    val focusLesson = remember { dayLessons.find { it.id == model.lastLessonId }?.id }
    val dayRequesters = remember { List(7) { FocusRequester() } }
    val selectedIndex = ChronoUnit.DAYS.between(start, selected).toInt().coerceIn(0, 6)

    Column(
        modifier = Modifier.fillMaxSize().padding(start = 24.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PageHeader("${start.format(shortDate)} – ${start.plusDays(6).format(shortDate)}", model.notice ?: error) {
            ContinueButton(model, week.orEmpty())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.width(220.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { model.moveWeek(-1) }) { Text("‹ Week") }
                    Button(onClick = { model.moveWeek(1) }) { Text("Week ›") }
                }
                for (offset in 0..6) {
                    val day = start.plusDays(offset.toLong())
                    val lessons = week?.filter { it.date == day.toString() }
                    DayRow(
                        day = day,
                        lessons = lessons,
                        selected = day == selected,
                        onSelect = { model.selectedDay = day },
                        modifier = Modifier
                            .focusRequester(dayRequesters[offset])
                            .firstFocus(focusLesson == null && day == initialDay, focused)
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(selected.format(dayTitle), style = MaterialTheme.typography.titleMedium)
                DayProgress(dayLessons)
                when {
                    week == null && error != null -> Button(onClick = { model.loadWeek() }) { Text("Retry") }
                    week == null -> Text("Loading...")
                    dayLessons.isEmpty() -> Text("No lessons on this day")
                    else -> key(selected) {
                        val state = rememberLazyListState(
                            dayLessons.indexOfFirst { it.id == focusLesson }.coerceAtLeast(0)
                        )
                        LazyColumn(
                            state = state,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(start = 8.dp, end = 32.dp, top = 4.dp, bottom = 32.dp)
                        ) {
                            items(dayLessons, key = { it.id }) { lesson ->
                                LessonLine(
                                    lesson = lesson,
                                    watched = model.progress[lesson.id],
                                    onClick = { model.openLesson(lesson) },
                                    modifier = Modifier
                                        // Left goes back to the chosen day, not to the nearest one,
                                        // which would change the list.
                                        .focusProperties { left = dayRequesters[selectedIndex] }
                                        .firstFocus(lesson.id == focusLesson, focused)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayRow(
    day: LocalDate,
    lessons: List<ScheduledLesson>?,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier
) {
    val today = day == LocalDate.now()
    val overdue = lessons.orEmpty().any { it.isOverdue() }
    Card(
        onClick = onSelect,
        // Moving along the days is enough to see them.
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onSelect() },
        scale = CardDefaults.scale(focusedScale = 1.04f),
        colors = CardDefaults.colors(
            containerColor = when {
                overdue -> overdueBackground()
                selected -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
            focusedContainerColor = if (overdue) overdueBackground() else MaterialTheme.colorScheme.inverseSurface
        ),
        // The chosen day has a frame, which also shows on a red one.
        border = CardDefaults.border(
            border = if (selected) Border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary)) else Border.None,
            focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface))
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = day.format(dayName) + if (today) " · Today" else "",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (today) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = when {
                    lessons == null -> "…"
                    lessons.isEmpty() -> "–"
                    lessons.all { it.status == "completed" } -> "✓"
                    else -> "${lessons.count { it.status == "completed" }}/${lessons.size}"
                },
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}
