@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.stabrise.school.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * Takes the focus when first shown, if it is the [target]. [done] belongs to the page, so
 * an item scrolled away and back does not take the focus again.
 */
@Composable
fun Modifier.firstFocus(target: Boolean, done: MutableState<Boolean>): Modifier {
    if (!target) return this
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!done.value) {
            withFrameNanos { }
            done.value = runCatching { requester.requestFocus() }.isSuccess
        }
    }
    return focusRequester(requester)
}

/**
 * A message with a button that takes the focus: without a focused item the remote does
 * nothing, not even Left to the side menu.
 */
@Composable
fun StatusPane(message: String, action: String, onClick: () -> Unit) {
    val done = remember(message) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(text = message, style = MaterialTheme.typography.titleMedium)
        // A new button for every message, so the focus follows it.
        key(message) {
            Button(onClick = onClick, modifier = Modifier.firstFocus(true, done)) { Text(action) }
        }
    }
}
