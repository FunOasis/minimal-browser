package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.MbColors

private data class MenuItemSpec(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    val dividerBefore: Boolean = false,
    val tag: String = ""
)

@Composable
fun OverflowMenuPopup(
    expanded: Boolean,
    tabCount: Int,
    canBookmark: Boolean,
    isBookmarked: Boolean,
    readerAvailable: Boolean,
    readerActive: Boolean,
    onDismiss: () -> Unit,
    onHome: () -> Unit,
    onReload: () -> Unit,
    onNewTab: () -> Unit,
    onTabs: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleReader: () -> Unit,
    onToggleBookmark: () -> Unit,
    onHistory: () -> Unit,
    onBookmarks: () -> Unit,
    onVault: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit
) {
    if (!expanded) return

    val items = listOf(
        MenuItemSpec("Home", onHome, tag = "menu_home"),
        MenuItemSpec("Reload", onReload, tag = "menu_reload"),
        MenuItemSpec("New tab", onNewTab, tag = "menu_new_tab"),
        MenuItemSpec("Tabs ($tabCount)", onTabs, tag = "menu_tabs"),
        MenuItemSpec("Find in page", onFindInPage, dividerBefore = true, tag = "menu_find"),
        MenuItemSpec(
            if (readerActive) "Exit reader mode" else "Reader mode",
            onToggleReader,
            enabled = readerAvailable || readerActive,
            tag = "menu_reader"
        ),
        MenuItemSpec(
            if (isBookmarked) "Remove bookmark" else "Bookmark this page",
            onToggleBookmark,
            enabled = canBookmark,
            tag = "menu_bookmark"
        ),
        MenuItemSpec("History", onHistory, dividerBefore = true, tag = "menu_history"),
        MenuItemSpec("Bookmarks", onBookmarks, tag = "menu_bookmarks"),
        MenuItemSpec("Saved passwords", onVault, tag = "menu_vault"),
        MenuItemSpec("Downloads", onDownloads, tag = "menu_downloads"),
        MenuItemSpec("Settings", onSettings, dividerBefore = true, tag = "menu_settings"),
        MenuItemSpec("Exit", onExit, danger = true, tag = "menu_exit")
    )

    Popup(
        alignment = androidx.compose.ui.Alignment.TopEnd,
        offset = IntOffset(-16, 128),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Surface(
            modifier = Modifier.width(224.dp),
            shape = RoundedCornerShape(14.dp),
            color = MbColors.PopupBg,
            border = BorderStroke(1.dp, MbColors.GlassBorder),
            shadowElevation = 18.dp
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                items.forEach { item ->
                    if (item.dividerBefore) {
                        HorizontalDivider(
                            color = MbColors.Divider,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (item.enabled) {
                                    Modifier.clickable {
                                        onDismiss()
                                        item.onClick()
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .then(if (item.tag.isNotEmpty()) Modifier.testTag(item.tag) else Modifier)
                            .background(androidx.compose.ui.graphics.Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        val color = when {
                            item.danger -> MbColors.Danger
                            item.enabled -> MbColors.IconPrimary
                            else -> MbColors.IconPrimary.copy(alpha = 0.35f)
                        }
                        Text(
                            text = item.label,
                            color = color,
                            fontSize = 14.sp,
                            fontWeight = if (item.danger) FontWeight.Medium else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}
