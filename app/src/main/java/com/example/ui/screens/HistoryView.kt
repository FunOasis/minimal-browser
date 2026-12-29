package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.HistoryEntry
import com.example.core.Scoring
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors

private enum class HistorySort { RECENT, AZ, MOST_VISITED }

@Composable
fun HistoryView(
    entries: List<HistoryEntry>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenNewTab: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearOlder: (Int) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(HistorySort.RECENT) }
    var sortExpanded by remember { mutableStateOf(false) }
    var clearExpanded by remember { mutableStateOf(false) }
    var confirmMode by remember { mutableStateOf("none") }

    val filtered = remember(entries, query, sortMode) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) entries else entries.filter {
            it.url.lowercase().contains(q) || it.title.lowercase().contains(q)
        }
        when (sortMode) {
            HistorySort.AZ -> list.sortedBy { (it.title.ifBlank { it.url }).lowercase() }
            HistorySort.MOST_VISITED -> list.sortedWith(
                compareByDescending<HistoryEntry> { it.visitCount }.thenByDescending { it.lastVisited }
            )
            HistorySort.RECENT -> list.sortedByDescending { it.lastVisited }
        }
    }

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
            GlassIconButton(onClick = onBack, tag = "history_back_button") {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = stringResource(R.string.label_history),
                color = MbColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Box {
                GlassIconButton(onClick = { sortExpanded = true }, tag = "history_sort_button") {
                    Icon(
                        Icons.Filled.SwapVert,
                        contentDescription = stringResource(R.string.cd_sort),
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = sortExpanded,
                    onDismissRequest = { sortExpanded = false },
                    containerColor = MbColors.PopupBg
                ) {
                    listOf(
                        HistorySort.RECENT to "Most recent",
                        HistorySort.AZ to "A–Z",
                        HistorySort.MOST_VISITED to "Most visited"
                    ).forEach { (mode, label) ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    label,
                                    color = if (sortMode == mode) MbColors.Accent else MbColors.IconPrimary,
                                    fontWeight = if (sortMode == mode) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                sortMode = mode
                                sortExpanded = false
                            }
                        )
                    }
                }
            }
            if (entries.isNotEmpty()) {
                Box {
                    TextButton(
                        onClick = { clearExpanded = true },
                        modifier = Modifier.testTag("history_clear_button")
                    ) {
                        Text("Clear", color = MbColors.Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    DropdownMenu(
                        expanded = clearExpanded,
                        onDismissRequest = { clearExpanded = false },
                        containerColor = MbColors.PopupBg
                    ) {
                        DropdownMenuItem(
                            text = { Text("Clear older than 30 days", color = MbColors.IconPrimary) },
                            onClick = {
                                clearExpanded = false
                                confirmMode = "older"
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear all", color = MbColors.Danger) },
                            onClick = {
                                clearExpanded = false
                                confirmMode = "all"
                            }
                        )
                    }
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
            SearchPill(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search history",
                tag = "history_search_input"
            )
            Spacer(Modifier.height(12.dp))

            if (filtered.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.History,
                    title = if (entries.isEmpty()) "No history yet" else "No matches"
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.url }) { entry ->
                        var menuOpen by remember { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MbColors.RowBg,
                            border = BorderStroke(1.dp, MbColors.RowBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(entry.url) }
                                    .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.06f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = MbColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title.ifBlank { Scoring.prettyHost(entry.url).ifBlank { entry.url } },
                                        color = MbColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = Scoring.prettyHost(entry.url).ifBlank { entry.url },
                                            color = MbColors.TextSecondary,
                                            fontSize = 12.sp,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text("· ${Scoring.formatAge(entry.lastVisited)}", color = MbColors.TextSecondary, fontSize = 12.sp)
                                        if (entry.visitCount > 1) {
                                            Text("· ${entry.visitCount}×", color = MbColors.TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(
                                            Icons.Filled.MoreVert,
                                            contentDescription = stringResource(R.string.cd_more_actions),
                                            tint = MbColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                        containerColor = MbColors.PopupBg
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Open", color = MbColors.IconPrimary) },
                                            onClick = { menuOpen = false; onOpen(entry.url) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Open in new tab", color = MbColors.IconPrimary) },
                                            onClick = { menuOpen = false; onOpenNewTab(entry.url) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Copy URL", color = MbColors.IconPrimary) },
                                            onClick = { menuOpen = false; onCopyUrl(entry.url) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete from history", color = MbColors.Danger) },
                                            onClick = { menuOpen = false; onDelete(entry.url) }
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

    if (confirmMode != "none") {
        AlertDialog(
            onDismissRequest = { confirmMode = "none" },
            containerColor = MbColors.PopupBg,
            title = {
                Text(
                    if (confirmMode == "older") "Clear older history?" else "Clear history?",
                    color = MbColors.TextPrimary
                )
            },
            text = {
                Text(
                    if (confirmMode == "older") {
                        "Every entry last visited more than 30 days ago will be removed. Recent entries are kept."
                    } else {
                        "All browsing history will be removed. This cannot be undone."
                    },
                    color = MbColors.TextSecondary
                )
            },
            dismissButton = {
                TextButton(onClick = { confirmMode = "none" }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val mode = confirmMode
                    confirmMode = "none"
                    if (mode == "older") onClearOlder(30) else onClearAll()
                }) {
                    Text("Clear", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
internal fun SearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    tag: String = ""
) {
    val brush = Brush.verticalGradient(listOf(MbColors.UrlFillTop, MbColors.UrlFillBottom))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(brush, RoundedCornerShape(21.dp))
            .border(1.dp, MbColors.GlassBorder, RoundedCornerShape(21.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = MbColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, color = MbColors.TextTertiary, fontSize = 14.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = MbColors.TextPrimary,
                    fontSize = 14.sp,
                    fontFamily = DmSansFontFamily
                ),
                cursorBrush = SolidColor(MbColors.Accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier)
            )
        }
    }
}

@Composable
internal fun EmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MbColors.TextTertiary,
            modifier = Modifier.size(38.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            color = MbColors.IconPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = MbColors.TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}
