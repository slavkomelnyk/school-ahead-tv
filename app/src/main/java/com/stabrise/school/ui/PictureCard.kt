@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.stabrise.school.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage

/** A picture card with its title and a small line under it. [modifier] sets the width and the focus. */
@Composable
fun PictureCard(
    imageUrl: String?,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    ratio: Float = 16f / 9f,
    scale: ContentScale = ContentScale.Crop
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Card(
            onClick = onClick,
            modifier = modifier.aspectRatio(ratio),
            shape = CardDefaults.shape(RoundedCornerShape(12.dp)),
            border = CardDefaults.border(
                focusedBorder = Border(
                    border = BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface),
                    shape = RoundedCornerShape(12.dp)
                )
            )
        ) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                AsyncImage(
                    model = imageUrl?.takeIf(String::isNotBlank),
                    contentDescription = title,
                    contentScale = scale,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(text = title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
