package com.example.ui.modals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.ui.components.MbModalDialog
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors

@Composable
fun SettingsModal(
    open: Boolean,
    host: String?,
    jsEnabled: Boolean,
    isDesktop: Boolean,
    isBlockingDisabled: Boolean,
    siteExceptionsCount: Int,
    onDismiss: () -> Unit,
    onToggleJs: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleSiteBlocking: () -> Unit,
    onOpenCustomFilters: () -> Unit,
    onOpenFreezeSettings: () -> Unit,
    onOpenSiteExceptions: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onResetSiteOverrides: () -> Unit,
    onClearCache: () -> Unit,
    onClearBrowserData: () -> Unit,
    onOpenAbout: () -> Unit
) {
    if (!open) return

    MbModalDialog(
        title = "Settings",
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
            }
        }
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            SettingRow("Toggle JavaScript: ${if (jsEnabled) "On" else "Off"}") { onDismiss(); onToggleJs() }
            if (!host.isNullOrBlank()) {
                SettingRow("Desktop site: ${if (isDesktop) "On" else "Off"}") { onDismiss(); onToggleDesktop() }
                SettingRow(
                    if (isBlockingDisabled) "Enable blocking on this site" else "Disable blocking on this site"
                ) { onDismiss(); onToggleSiteBlocking() }
            }
            HorizontalDivider(color = MbColors.Divider, modifier = Modifier.padding(vertical = 4.dp))
            SettingRow("Ad blocking", tag = "settings_ad_blocking") { onDismiss(); onOpenCustomFilters() }
            SettingRow("Auto-freeze tabs", tag = "settings_auto_freeze") { onDismiss(); onOpenFreezeSettings() }
            SettingRow(
                if (siteExceptionsCount > 0) "Site exceptions ($siteExceptionsCount)" else "Site exceptions",
                tag = "settings_site_exceptions"
            ) { onDismiss(); onOpenSiteExceptions() }
            HorizontalDivider(color = MbColors.Divider, modifier = Modifier.padding(vertical = 4.dp))
            SettingRow("Export backup (JSON)") { onDismiss(); onExportBackup() }
            SettingRow("Import backup (JSON)") { onDismiss(); onImportBackup() }
            HorizontalDivider(color = MbColors.Divider, modifier = Modifier.padding(vertical = 4.dp))
            SettingRow("Reset all site settings") { onDismiss(); onResetSiteOverrides() }
            SettingRow("Clear cache") { onDismiss(); onClearCache() }
            SettingRow("Clear browser data") { onDismiss(); onClearBrowserData() }
            HorizontalDivider(color = MbColors.Divider, modifier = Modifier.padding(vertical = 4.dp))
            SettingRow("About", tag = "settings_about") { onDismiss(); onOpenAbout() }
        }
    }
}

@Composable
private fun SettingRow(
    label: String,
    tag: String = "",
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Text(text = label, color = MbColors.IconPrimary, fontSize = 14.sp)
    }
}

private val FREEZE_OPTIONS = listOf(
    1 to "1 min",
    2 to "2 min",
    5 to "5 min",
    10 to "10 min",
    30 to "30 min",
    0 to "Never"
)

@Composable
fun FreezeSettingsModal(
    open: Boolean,
    fgMinutes: Int,
    bgMinutes: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    if (!open) return
    var fg by remember(open, fgMinutes) { mutableIntStateOf(fgMinutes) }
    var bg by remember(open, bgMinutes) { mutableIntStateOf(bgMinutes) }

    MbModalDialog(
        title = "Auto-freeze tabs",
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = MbColors.TextSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSave(fg, bg); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = MbColors.Accent),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Save", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            FreezeOptionPicker(
                title = "Inactive tabs (foreground)",
                description = "Non-active tabs not touched for this long are frozen to save CPU.",
                selectedMinutes = fg,
                onSelect = { fg = it }
            )
            FreezeOptionPicker(
                title = "All tabs (background)",
                description = "When the app is backgrounded, every tab older than this is frozen.",
                selectedMinutes = bg,
                onSelect = { bg = it }
            )
        }
    }
}

@Composable
private fun FreezeOptionPicker(
    title: String,
    description: String,
    selectedMinutes: Int,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = FREEZE_OPTIONS.firstOrNull { it.first == selectedMinutes }?.second ?: "$selectedMinutes min"
    Column {
        Text(title, color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(description, color = MbColors.TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Box {
            Surface(
                onClick = { expanded = true },
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF141416),
                border = BorderStroke(1.dp, MbColors.GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = selectedLabel,
                    color = MbColors.TextPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MbColors.PopupBg
            ) {
                FREEZE_OPTIONS.forEach { (value, label) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                label,
                                color = if (value == selectedMinutes) MbColors.Accent else MbColors.IconPrimary,
                                fontWeight = if (value == selectedMinutes) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        onClick = { onSelect(value); expanded = false }
                    )
                }
            }
        }
    }
}

@Composable
fun SiteExceptionsModal(
    open: Boolean,
    desktopHosts: List<String>,
    disabledHosts: List<String>,
    vaultNeverSaveHosts: List<String>,
    onDismiss: () -> Unit,
    onRemoveDesktopHost: (String) -> Unit,
    onRemoveDisabledHost: (String) -> Unit,
    onRemoveNeverSaveHost: (String) -> Unit,
    onResetAll: () -> Unit
) {
    if (!open) return
    val total = desktopHosts.size + disabledHosts.size + vaultNeverSaveHosts.size

    MbModalDialog(
        title = "Site exceptions",
        subtitle = "$total saved site override${if (total == 1) "" else "s"}",
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onResetAll, enabled = total > 0) {
                    Text(
                        "Reset all",
                        color = MbColors.Danger.copy(alpha = if (total > 0) 1f else 0.35f),
                        fontWeight = FontWeight.Medium
                    )
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Done", color = MbColors.TextPrimary)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            ExceptionGroup("Blocking disabled", Icons.Filled.Shield, disabledHosts, "Ad blocking is enabled on all sites.", onRemoveDisabledHost)
            ExceptionGroup("Desktop site mode", Icons.Filled.DesktopWindows, desktopHosts, "No sites forced to desktop layout.", onRemoveDesktopHost)
            ExceptionGroup("Never save passwords", Icons.Filled.Key, vaultNeverSaveHosts, "Password prompts are allowed on all sites.", onRemoveNeverSaveHost)
        }
    }
}

@Composable
private fun ExceptionGroup(
    title: String,
    icon: ImageVector,
    hosts: List<String>,
    emptyLabel: String,
    onRemove: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MbColors.TextSecondary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, color = MbColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(hosts.size.toString(), color = MbColors.TextSecondary, fontSize = 11.sp)
        }
        if (hosts.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.White.copy(alpha = 0.02f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(emptyLabel, color = MbColors.TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
            }
        } else {
            hosts.forEach { h ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MbColors.RowBg,
                    border = BorderStroke(1.dp, MbColors.RowBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            h,
                            color = Color(0xFFE5E5E5),
                            fontSize = 12.sp,
                            fontFamily = JetBrainsMonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemove(h) }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_remove),
                                tint = MbColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BlockedRequestsModal(
    open: Boolean,
    pageHost: String,
    blockedCount: Int,
    blockedItems: List<String>,
    onDismiss: () -> Unit,
    onAllowHost: (String) -> Unit,
    onPauseSite: () -> Unit
) {
    if (!open) return

    MbModalDialog(
        title = "Blocked on this page",
        subtitle = "$blockedCount request${if (blockedCount == 1) "" else "s"} blocked on $pageHost",
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = { onDismiss(); onPauseSite() }) {
                    Text("Pause on site", color = MbColors.Danger, fontWeight = FontWeight.Medium)
                }
                TextButton(onClick = onDismiss) {
                    Text("Done", color = MbColors.TextPrimary)
                }
            }
        }
    ) {
        if (blockedItems.isEmpty()) {
            Text(
                "No blocked host details captured.",
                color = MbColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(20.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(blockedItems, key = { it }) { item ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MbColors.RowBg,
                        border = BorderStroke(1.dp, MbColors.RowBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item,
                                color = MbColors.BlockedGreen,
                                fontSize = 12.sp,
                                fontFamily = JetBrainsMonoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onAllowHost(item) }) {
                                Text("Allow", color = MbColors.Accent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutModal(
    open: Boolean,
    onDismiss: () -> Unit,
    onOpenRepo: () -> Unit
) {
    if (!open) return

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MbColors.PopupBg,
            border = BorderStroke(1.dp, MbColors.GlassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "MINIMAL BROWSER",
                    color = MbColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.about_edition),
                    color = MbColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(18.dp))
                TextButton(onClick = { onDismiss(); onOpenRepo() }) {
                    Text(
                        text = stringResource(R.string.about_author),
                        color = MbColors.Accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("OK", color = MbColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
