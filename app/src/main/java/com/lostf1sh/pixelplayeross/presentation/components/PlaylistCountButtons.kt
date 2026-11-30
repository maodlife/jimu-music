package com.lostf1sh.pixelplayeross.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lostf1sh.pixelplayeross.R

@Composable
internal fun PlaylistCountButton(title: String, count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.playlist_count_increment, title, count)
    IconButton(
        onClick = onClick,
        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = label },
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 36.dp, minHeight = 34.dp)
                .background(if (count > 1) colors.primaryContainer else colors.surfaceContainerHigh, RoundedCornerShape(12.dp))
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = count.toString(), maxLines = 1,
                color = if (count > 1) colors.onPrimaryContainer else colors.onSurfaceVariant,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun PlaylistResetCountButton(title: String, count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = count > 1, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Rounded.RestartAlt, stringResource(R.string.playlist_count_reset, title), Modifier.size(20.dp))
    }
}
