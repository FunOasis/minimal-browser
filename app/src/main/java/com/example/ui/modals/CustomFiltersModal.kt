package com.example.ui.modals

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.BlocklistEntry
import com.example.core.CosmeticEntry
import com.example.core.FilterKind
import com.example.core.FilterPreset
import com.example.core.FilterPresets
import com.example.core.FilterStats
import com.example.core.Scoring
import com.example.ui.components.MbModalDialog
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors

private val REFRESH_OPTIONS = listOf(
    0 to "Manual only",
    12 to "Every 12 hours",
    24 to "Daily",
    168 to "Weekly"
)

@Composable
fun CustomFiltersModal(
    open: Boolean,
    blocklistEntries: List<BlocklistEntry>,
    cosmeticEntries: List<CosmeticEntry>,
    customBlocklist: String,
    customFilters: String,
    autoRefreshHours: Int,
    stats: FilterStats,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<String>, List<String>, String, String, Int) -> Unit,
    onClearCustom: () -> Unit,
    onRemoveBlocklist: (String) -> Unit,
    onRemoveCosmetic: (String) -> Unit,
    onRefreshAll: () -> Unit
) {
    if (!open) return

    var subsText by remember(open, blocklistEntries) {
        mutableStateOf(blocklistEntries.joinToString("\n") { it.url })
    }
    var cosmeticsText by remember(open, cosmeticEntries) {
        mutableStateOf(cosmeticEntries.joinToString("\n") { it.url })
    }
    var hostsText by remember(open, customBlocklist) { mutableStateOf(customBlocklist) }
    var patternsText by remember(open, customFilters) { mutableStateOf(customFilters) }
    var refreshHours by remember(open, autoRefreshHours) { mutableIntStateOf(autoRefreshHours) }
    var refreshMenuOpen by remember { mutableStateOf(false) }

    fun parseUrls(raw: String): List<String> = raw.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith('#') && !it.startsWith('!') }
        .distinct()
        .toList()

    val activeBlockUrls = remember(subsText) { parseUrls(subsText).toSet() }
    val activeCosUrls = remember(cosmeticsText) { parseUrls(cosmeticsText).toSet() }

    fun togglePreset(preset: FilterPreset) {
        if (preset.kind == FilterKind.BLOCKLIST) {
            val next = parseUrls(subsText).toMutableSet()
            if (!next.add(preset.url)) next.remove(preset.url)
            subsText = next.joinToString("\n")
        } else {
            val next = parseUrls(cosmeticsText).toMutableSet()
            if (!next.add(preset.url)) next.remove(preset.url)
            cosmeticsText = next.joinToString("\n")
        }
    }

    val summaryParts = buildList {
        add("${stats.hosts} hosts")
        if (stats.allowHosts > 0) add("${stats.allowHosts} allow")
        add("${stats.patterns} patterns")
        if (stats.exceptions > 0) add("${stats.exceptions} exceptions")
        add("${stats.cosmetics} cosmetic")
    }.joinToString(" · ")

    val textColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MbColors.AccentBorder,
        unfocusedBorderColor = MbColors.GlassBorder,
        focusedTextColor = MbColors.TextPrimary,
        unfocusedTextColor = MbColors.TextPrimary,
        cursorColor = MbColors.Accent,
        focusedPlaceholderColor = MbColors.TextTertiary,
        unfocusedPlaceholderColor = MbColors.TextTertiary
    )

    MbModalDialog(
        title = "Ad blocking",
        subtitle = "Active: $summaryParts",
        onDismiss = onDismiss,
        footer = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            hostsText = ""
                            patternsText = ""
                            onClearCustom()
                        }
                    ) {
                        Text("Clear", color = MbColors.Danger, fontSize = 13.sp)
                    }
                    if (blocklistEntries.isNotEmpty() || cosmeticEntries.isNotEmpty()) {
                        IconButton(enabled = !saving, onClick = onRefreshAll) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = "Refresh all lists",
                                tint = MbColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = MbColors.TextSecondary, fontSize = 13.sp)
                    }
                    Button(
                        enabled = !saving,
                        onClick = {
                            onSave(
                                parseUrls(subsText),
                                parseUrls(cosmeticsText),
                                hostsText,
                                patternsText,
                                refreshHours
                            )
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MbColors.Accent),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (saving) "Fetching…" else "Save", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 500.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Curated opt-in presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Curated presets", color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Opt-in · tap to toggle", color = MbColors.TextSecondary, fontSize = 11.sp)
                }
                FilterPresets.ALL.forEach { preset ->
                    val selected = if (preset.kind == FilterKind.BLOCKLIST) {
                        preset.url in activeBlockUrls
                    } else {
                        preset.url in activeCosUrls
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MbColors.AccentSoft else Color.White.copy(alpha = 0.03f))
                            .border(
                                1.dp,
                                if (selected) MbColors.AccentBorder else MbColors.GlassBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { togglePreset(preset) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) MbColors.Accent else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (selected) MbColors.Accent else Color.White.copy(alpha = 0.25f),
                                    RoundedCornerShape(6.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (selected) Icons.Filled.Check else Icons.Filled.Add,
                                contentDescription = null,
                                tint = if (selected) Color.White else MbColors.TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.name, color = MbColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(preset.description, color = MbColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                            Text(
                                preset.kind.name,
                                color = MbColors.TextSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
            }

            // Auto-refresh interval
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.03f),
                border = BorderStroke(1.dp, MbColors.RowBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-refresh lists", color = MbColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Uses conditional checks to skip unchanged lists.", color = MbColors.TextSecondary, fontSize = 11.sp)
                    }
                    Box {
                        val label = REFRESH_OPTIONS.firstOrNull { it.first == refreshHours }?.second ?: "Daily"
                        Surface(
                            onClick = { refreshMenuOpen = true },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF141416),
                            border = BorderStroke(1.dp, MbColors.GlassBorder)
                        ) {
                            Text(label, color = MbColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                        DropdownMenu(
                            expanded = refreshMenuOpen,
                            onDismissRequest = { refreshMenuOpen = false },
                            containerColor = MbColors.PopupBg
                        ) {
                            REFRESH_OPTIONS.forEach { (h, lbl) ->
                                DropdownMenuItem(
                                    text = { Text(lbl, color = if (h == refreshHours) MbColors.Accent else MbColors.IconPrimary) },
                                    onClick = { refreshHours = h; refreshMenuOpen = false }
                                )
                            }
                        }
                    }
                }
            }

            // Host subscriptions
            FilterTextArea(
                title = "Subscription URLs",
                helper = "One URL per line. Supports hosts-file, ABP ||domain^, @@ allowlists, and \$third-party / \$domain= rules.",
                value = subsText,
                onValueChange = { subsText = it },
                placeholder = "https://example.com/list.txt",
                colors = textColors
            )

            // Blocklist warehouse
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Warehouse", color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (blocklistEntries.isEmpty()) {
                    Text("No lists cached yet. Pick a preset or paste URLs above and press Save.", color = MbColors.TextSecondary, fontSize = 12.sp)
                } else {
                    blocklistEntries.forEach { entry ->
                        WarehouseRow(
                            url = entry.url,
                            subtitle = if (entry.ok) {
                                "${entry.hostCount} rules · ${Scoring.formatBytes(entry.byteSize)} · ${Scoring.formatAge(entry.lastFetched)}"
                            } else {
                                "Failed: ${entry.error ?: "unknown"}"
                            },
                            failed = !entry.ok,
                            onRemove = { onRemoveBlocklist(entry.url) }
                        )
                    }
                }
            }

            // Cosmetic subscriptions
            FilterTextArea(
                title = "Cosmetic subscriptions",
                helper = "EasyList-format lists (## and #@# rules) injected as a single CSS block per page.",
                value = cosmeticsText,
                onValueChange = { cosmeticsText = it },
                placeholder = "https://easylist.to/easylist/easylist.txt",
                colors = textColors
            )

            // Cosmetic warehouse
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Cosmetic warehouse", color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (cosmeticEntries.isEmpty()) {
                    Text("No cosmetic lists cached.", color = MbColors.TextSecondary, fontSize = 12.sp)
                } else {
                    cosmeticEntries.forEach { entry ->
                        WarehouseRow(
                            url = entry.url,
                            subtitle = if (entry.ok) {
                                "${entry.ruleCount} rules · ${Scoring.formatBytes(entry.byteSize)} · ${Scoring.formatAge(entry.lastFetched)}"
                            } else {
                                "Failed: ${entry.error ?: "unknown"}"
                            },
                            failed = !entry.ok,
                            onRemove = { onRemoveCosmetic(entry.url) }
                        )
                    }
                }
            }

            // Custom blocklist
            FilterTextArea(
                title = "Custom blocklist",
                helper = "One hostname per line. Subdomains are blocked automatically.",
                value = hostsText,
                onValueChange = { hostsText = it },
                placeholder = "doubleclick.net",
                colors = textColors
            )

            // Custom URL patterns
            FilterTextArea(
                title = "Custom URL patterns & exceptions",
                helper = "One URL substring per line. Prefix with @@ for exception rules.",
                value = patternsText,
                onValueChange = { patternsText = it },
                placeholder = "/ads/",
                colors = textColors
            )
        }
    }
}

@Composable
private fun FilterTextArea(
    title: String,
    helper: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    colors: androidx.compose.material3.TextFieldColors
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = MbColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(helper, color = MbColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(2.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp) },
            textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, color = MbColors.TextPrimary),
            minLines = 2,
            maxLines = 4,
            colors = colors,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun WarehouseRow(
    url: String,
    subtitle: String,
    failed: Boolean,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MbColors.RowBg,
        border = BorderStroke(1.dp, MbColors.RowBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(url, color = MbColors.TextPrimary, fontSize = 12.sp, fontFamily = JetBrainsMonoFontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = if (failed) MbColors.Danger else MbColors.TextSecondary, fontSize = 11.sp)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.cd_remove), tint = MbColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}
