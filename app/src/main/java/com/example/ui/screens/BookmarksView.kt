package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.BookmarkEntry
import com.example.core.Scoring
import com.example.ui.components.GlassIconButton
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors

private enum class BookmarkSort { RECENT, AZ }

@Composable
fun BookmarksView(
    entries: List<BookmarkEntry>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenNewTab: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(BookmarkSort.RECENT) }
    var sortExpanded by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = remember(entries, query, sortMode) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) entries else entries.filter {
            it.url.lowercase().contains(q) || it.title.lowercase().contains(q)
        }
        when (sortMode) {
            BookmarkSort.AZ -> list.sortedBy { (it.title.ifBlank { it.url }).lowercase() }
            BookmarkSort.RECENT -> list.sortedByDescending { it.createdAt }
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
            GlassIconButton(onClick = onBack, tag = "bookmarks_back_button") {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = stringResource(R.string.label_bookmarks),
                color = MbColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Box {
                GlassIconButton(onClick = { sortExpanded = true }, tag = "bookmarks_sort_button") {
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
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Most recent",
                                color = if (sortMode == BookmarkSort.RECENT) MbColors.Accent else MbColors.IconPrimary
                            )
                        },
                        onClick = { sortMode = BookmarkSort.RECENT; sortExpanded = false }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                "A–Z",
                                color = if (sortMode == BookmarkSort.AZ) MbColors.Accent else MbColors.IconPrimary
                            )
                        },
                        onClick = { sortMode = BookmarkSort.AZ; sortExpanded = false }
                    )
                }
            }
            if (entries.isNotEmpty()) {
                TextButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.testTag("bookmarks_clear_button")
                ) {
                    Text("Clear all", color = MbColors.Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
                placeholder = "Search bookmarks",
                tag = "bookmarks_search_input"
            )
            Spacer(Modifier.height(12.dp))

            if (filtered.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.Bookmark,
                    title = if (entries.isEmpty()) "No bookmarks yet" else "No matches"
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
                                        .background(MbColors.AccentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Bookmark,
                                        contentDescription = null,
                                        tint = MbColors.Accent,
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
                                        Text("· ${Scoring.formatAge(entry.createdAt)}", color = MbColors.TextSecondary, fontSize = 12.sp)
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
                                            text = { Text("Delete bookmark", color = MbColors.Danger) },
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

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = MbColors.PopupBg,
            title = { Text("Clear bookmarks?", color = MbColors.TextPrimary) },
            text = { Text("All bookmarks will be removed. This cannot be undone.", color = MbColors.TextSecondary) },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearAll()
                }) {
                    Text("Clear", color = MbColors.Danger, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}
