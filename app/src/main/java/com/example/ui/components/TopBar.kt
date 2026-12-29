package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.HistoryEntry
import com.example.core.Scoring
import com.example.core.TabState
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors

@Composable
fun TopBar(
    tab: TabState,
    activeIndex: Int,
    totalTabs: Int,
    history: List<HistoryEntry>,
    findOpen: Boolean,
    findQuery: String,
    findActive: Int,
    findTotal: Int,
    readerActive: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenTabs: () -> Unit,
    onToggleJs: () -> Unit,
    onShowBlocked: () -> Unit,
    onToggleMenu: () -> Unit,
    onToggleReader: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onFindNext: (Boolean) -> Unit,
    onFindClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputVal by remember(tab.id) { mutableStateOf(Scoring.displayUrl(tab.url)) }
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val findFocus = remember { FocusRequester() }

    LaunchedEffect(tab.id, tab.url, focused) {
        if (!focused) {
            inputVal = Scoring.displayUrl(tab.url)
        }
    }

    LaunchedEffect(findOpen) {
        if (findOpen) {
            runCatching { findFocus.requestFocus() }
        }
    }

    val suggestions = remember(focused, inputVal, history) {
        if (focused) Scoring.getSuggestions(history, inputVal, 6) else emptyList()
    }

    val urlBrush = Brush.verticalGradient(
        colors = listOf(MbColors.UrlFillTop, MbColors.UrlFillBottom)
    )
    val badgeBrush = Brush.verticalGradient(
        colors = listOf(MbColors.UrlFillTop, MbColors.UrlFillBottom)
    )

    Column(modifier = modifier.background(MbColors.Black)) {
        if (!findOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                GlassIconButton(
                    onClick = onBack,
                    enabled = tab.canGoBack || readerActive,
                    tag = "topbar_back_button"
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Tab count badge
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .widthIn(min = 42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(badgeBrush, RoundedCornerShape(10.dp))
                        .border(1.dp, MbColors.GlassBorder, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenTabs)
                        .testTag("open_tabs_button")
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${activeIndex + 1}/$totalTabs",
                        color = MbColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Address bar pill
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(urlBrush, RoundedCornerShape(21.dp))
                        .border(
                            width = if (focused) 1.5.dp else 1.dp,
                            color = if (focused) MbColors.AccentBorder else MbColors.GlassBorder,
                            shape = RoundedCornerShape(21.dp)
                        )
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tab.url.isNotEmpty() && !tab.url.startsWith("minimal://")) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = null,
                            tint = MbColors.TextSecondary,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(14.dp)
                        )
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputVal.isEmpty()) {
                            Text(
                                text = stringResource(R.string.url_placeholder),
                                color = MbColors.TextTertiary,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = inputVal,
                            onValueChange = { inputVal = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MbColors.TextPrimary,
                                fontSize = 14.sp,
                                fontFamily = DmSansFontFamily
                            ),
                            cursorBrush = SolidColor(MbColors.Accent),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val v = inputVal.trim()
                                    if (v.isNotEmpty()) {
                                        focused = false
                                        focusManager.clearFocus()
                                        onNavigate(v)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { st -> focused = st.isFocused }
                                .testTag("address_bar_input")
                        )
                    }

                    if (tab.readerAvailable || readerActive) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (readerActive) MbColors.Accent.copy(alpha = 0.25f) else Color.Transparent
                                )
                                .clickable(onClick = onToggleReader)
                                .testTag("reader_mode_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                                contentDescription = stringResource(R.string.cd_reader_mode),
                                tint = if (readerActive) Color(0xFF9CB0FF) else Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    // Per-tab JS toggle chip
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(24.dp)
                            .widthIn(min = 28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (tab.javaScriptEnabled) Color.White.copy(alpha = 0.06f)
                                else MbColors.DangerSoft
                            )
                            .border(
                                1.dp,
                                if (tab.javaScriptEnabled) Color.Transparent else MbColors.DangerBorder,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable(onClick = onToggleJs)
                            .testTag("js_toggle_chip")
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.label_js),
                            color = if (tab.javaScriptEnabled) Color.White.copy(alpha = 0.5f) else MbColors.Danger,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    }

                    // Blocked shield count pill
                    if (tab.blockedCount > 0) {
                        Spacer(Modifier.width(2.dp))
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MbColors.BlockedGreenSoft)
                                .border(1.dp, MbColors.BlockedGreenBorder, RoundedCornerShape(6.dp))
                                .clickable(onClick = onShowBlocked)
                                .testTag("blocked_count_badge")
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = stringResource(R.string.cd_blocked_requests),
                                tint = MbColors.BlockedGreen,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = tab.blockedCount.toString(),
                                color = MbColors.BlockedGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Overflow menu button
                GlassIconButton(
                    onClick = onToggleMenu,
                    shape = RoundedCornerShape(12.dp),
                    tag = "overflow_menu_button"
                ) {
                    Icon(
                        imageVector = Icons.Filled.Menu,
                        contentDescription = stringResource(R.string.cd_menu),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Autocomplete dropdown
            if (suggestions.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MbColors.PopupBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MbColors.GlassBorder),
                    shadowElevation = 12.dp
                ) {
                    Column {
                        suggestions.forEachIndexed { idx, entry ->
                            if (idx > 0) HorizontalDivider(color = MbColors.Divider)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        focused = false
                                        inputVal = Scoring.displayUrl(entry.url)
                                        focusManager.clearFocus()
                                        onNavigate(entry.url)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = entry.title.ifBlank { Scoring.prettyHost(entry.url) },
                                    color = MbColors.IconPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.url,
                                    color = MbColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Find in page bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(urlBrush, RoundedCornerShape(21.dp))
                        .border(1.5.dp, MbColors.AccentBorder, RoundedCornerShape(21.dp))
                        .padding(start = 14.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (findQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.find_placeholder),
                                color = MbColors.TextTertiary,
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = findQuery,
                            onValueChange = onFindQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MbColors.TextPrimary,
                                fontSize = 14.sp,
                                fontFamily = DmSansFontFamily
                            ),
                            cursorBrush = SolidColor(MbColors.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onFindNext(true) }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(findFocus)
                                .testTag("find_input")
                        )
                    }
                    if (findQuery.isNotBlank()) {
                        Text(
                            text = if (findTotal == 0) stringResource(R.string.no_matches) else "$findActive/$findTotal",
                            color = if (findTotal == 0) MbColors.Danger else MbColors.TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                    IconButton(onClick = { onFindNext(false) }, enabled = findTotal > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_previous_match),
                            tint = MbColors.IconPrimary.copy(alpha = if (findTotal > 0) 1f else 0.3f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = { onFindNext(true) }, enabled = findTotal > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.cd_next_match),
                            tint = MbColors.IconPrimary.copy(alpha = if (findTotal > 0) 1f else 0.3f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                GlassIconButton(
                    onClick = onFindClose,
                    shape = RoundedCornerShape(12.dp),
                    tag = "close_find_button"
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close_find),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 2dp loading progress bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.Transparent)
        ) {
            if (tab.loading) {
                val frac = (tab.progress.coerceIn(8, 100)) / 100f
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .height(2.dp)
                        .background(MbColors.Accent)
                )
            }
        }
    }
}
