package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.ReadableArticle
import com.example.core.ReaderBlock
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MbColors

private enum class ReaderTheme(val label: String) {
    OBSIDIAN("Obsidian"),
    SEPIA("Sepia"),
    PAPER("Paper")
}

@Composable
fun ReaderView(
    article: ReadableArticle,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    var theme by remember { mutableStateOf(ReaderTheme.OBSIDIAN) }
    var fontSize by remember { mutableIntStateOf(18) }

    val (bg, text, meta, border, quoteBg, codeBg, activeBg, activeFg) = when (theme) {
        ReaderTheme.OBSIDIAN -> ReaderPalette(
            bg = MbColors.ReaderObsidianBg,
            text = MbColors.ReaderObsidianText,
            meta = MbColors.ReaderObsidianMeta,
            border = Color.White.copy(alpha = 0.1f),
            quoteBg = Color.White.copy(alpha = 0.04f),
            codeBg = Color.White.copy(alpha = 0.07f),
            activeBg = MbColors.Accent,
            activeFg = Color.White
        )
        ReaderTheme.SEPIA -> ReaderPalette(
            bg = MbColors.ReaderSepiaBg,
            text = MbColors.ReaderSepiaText,
            meta = MbColors.ReaderSepiaMeta,
            border = Color(0x262B241A),
            quoteBg = Color(0x0D2B241A),
            codeBg = Color(0x142B241A),
            activeBg = MbColors.ReaderSepiaText,
            activeFg = MbColors.ReaderSepiaBg
        )
        ReaderTheme.PAPER -> ReaderPalette(
            bg = MbColors.ReaderPaperBg,
            text = MbColors.ReaderPaperText,
            meta = MbColors.ReaderPaperMeta,
            border = Color(0x1A000000),
            quoteBg = Color(0x08000000),
            codeBg = Color(0x0F000000),
            activeBg = MbColors.ReaderPaperText,
            activeFg = Color.White
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
    ) {
        // Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${article.readingMinutes} min read",
                color = meta,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, border, RoundedCornerShape(8.dp))
                ) {
                    ReaderTheme.entries.forEach { t ->
                        val selected = theme == t
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .background(if (selected) activeBg else Color.Transparent)
                                .clickable { theme = t }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = t.label,
                                color = if (selected) activeFg else meta,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, border, RoundedCornerShape(8.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { fontSize = (fontSize - 2).coerceAtLeast(14) }) {
                        Icon(
                            Icons.Filled.Remove,
                            contentDescription = stringResource(R.string.cd_decrease_text),
                            tint = text,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = fontSize.toString(),
                        color = meta,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    IconButton(onClick = { fontSize = (fontSize + 2).coerceAtMost(26) }) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = stringResource(R.string.cd_increase_text),
                            tint = text,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = text,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = border)

        // Article body
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column(modifier = Modifier.padding(top = 24.dp, bottom = 12.dp)) {
                        Text(
                            text = article.siteName.uppercase(),
                            color = meta,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = article.title,
                            color = text,
                            fontSize = 26.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!article.byline.isNullOrBlank()) {
                                Text(text = "By ${article.byline}", color = meta, fontSize = 13.sp)
                            }
                            Text(text = "${article.wordCount} words", color = meta, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(16.dp))
                        HorizontalDivider(color = border)
                    }
                }

                itemsIndexed(article.blocks) { _, block ->
                    when (block) {
                        is ReaderBlock.Heading -> Text(
                            text = block.text,
                            color = text,
                            fontSize = (fontSize + if (block.level == 2) 5 else 2).sp,
                            lineHeight = (fontSize + 10).sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        is ReaderBlock.Paragraph -> Text(
                            text = block.text,
                            color = text,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.65f).sp
                        )
                        is ReaderBlock.Quote -> Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                                .background(quoteBg)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .heightIn(min = 36.dp)
                                    .background(if (theme == ReaderTheme.SEPIA) Color(0xFF8C6D3F) else MbColors.Accent)
                            )
                            Text(
                                text = block.text,
                                color = text.copy(alpha = 0.85f),
                                fontSize = fontSize.sp,
                                lineHeight = (fontSize * 1.6f).sp,
                                fontStyle = FontStyle.Italic,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        is ReaderBlock.Code -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(codeBg)
                                .horizontalScroll(rememberScrollState())
                                .padding(14.dp)
                        ) {
                            Text(
                                text = block.text,
                                color = text,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = (fontSize * 0.8f).sp,
                                lineHeight = (fontSize * 1.3f).sp
                            )
                        }
                        is ReaderBlock.ListBlock -> Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            block.items.forEachIndexed { idx, item ->
                                Row {
                                    Text(
                                        text = if (block.ordered) "${idx + 1}. " else "• ",
                                        color = meta,
                                        fontSize = fontSize.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = item,
                                        color = text,
                                        fontSize = fontSize.sp,
                                        lineHeight = (fontSize * 1.55f).sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        is ReaderBlock.ImageBlock -> Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AsyncImage(
                                model = block.src,
                                contentDescription = block.alt.ifBlank { "Article image" },
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            if (block.alt.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = block.alt,
                                    color = meta,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(48.dp)) }
            }
        }
    }
}

private data class ReaderPalette(
    val bg: Color,
    val text: Color,
    val meta: Color,
    val border: Color,
    val quoteBg: Color,
    val codeBg: Color,
    val activeBg: Color,
    val activeFg: Color
)
