package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.DownloadEntry
import com.example.core.DownloadStatus
import com.example.core.Scoring
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.MbColors

@Composable
fun DownloadsView(
    entries: List<DownloadEntry>,
    onBack: () -> Unit,
    onDownloadAgain: (String, String) -> Unit,
    onCancel: (Long) -> Unit,
    onCopyUrl: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val hasCompleted = entries.any { it.status == DownloadStatus.COMPLETED }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MbColors.Black)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassIconButton(onClick = onBack, tag = "downloads_back_button") {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = stringResource(R.string.label_downloads),
                color = MbColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (hasCompleted) {
                TextButton(
                    onClick = onClearCompleted,
                    modifier = Modifier.testTag("downloads_clear_completed")
                ) {
                    Text("Clear completed", color = MbColors.TextSecondary, fontSize = 13.sp)
                }
            }
        }
        HorizontalDivider(color = MbColors.Divider)

        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (entries.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.Download,
                    title = "No downloads yet",
                    subtitle = "Files you download will show up here"
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val statusText = when (entry.status) {
                            DownloadStatus.COMPLETED ->
                                "Completed · ${Scoring.formatBytes(entry.size)} · ${Scoring.formatAge(entry.timestamp)}"
                            DownloadStatus.RUNNING ->
                                "Downloading${entry.progress?.let { " · $it%" } ?: ""}"
                            DownloadStatus.FAILED ->
                                "Failed${entry.error?.let { " ($it)" } ?: ""}"
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MbColors.RowBg,
                            border = BorderStroke(1.dp, MbColors.RowBorder)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.06f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.Description,
                                            contentDescription = null,
                                            tint = MbColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.name,
                                            color = MbColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = statusText,
                                            color = if (entry.status == DownloadStatus.FAILED) MbColors.Danger else MbColors.TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (entry.status == DownloadStatus.RUNNING) {
                                        IconButton(onClick = { onCancel(entry.id) }) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.cd_cancel_download),
                                                tint = MbColors.Danger,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        IconButton(onClick = { onDownloadAgain(entry.url, entry.name) }) {
                                            Icon(
                                                Icons.Filled.Download,
                                                contentDescription = stringResource(R.string.cd_download_again),
                                                tint = MbColors.TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onCopyUrl(entry.url) }) {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = stringResource(R.string.cd_copy_url),
                                            tint = MbColors.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDelete(entry.id) }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = stringResource(R.string.cd_remove),
                                            tint = MbColors.TextSecondary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                if (entry.status == DownloadStatus.RUNNING) {
                                    LinearProgressIndicator(
                                        progress = { ((entry.progress ?: 0) / 100f).coerceIn(0f, 1f) },
                                        color = MbColors.Accent,
                                        trackColor = Color.White.copy(alpha = 0.08f),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
