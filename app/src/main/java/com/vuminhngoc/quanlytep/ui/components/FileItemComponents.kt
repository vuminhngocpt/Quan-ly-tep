package com.vuminhngoc.quanlytep.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vuminhngoc.quanlytep.model.FileNode
import com.vuminhngoc.quanlytep.model.ItemKind
import com.vuminhngoc.quanlytep.ui.theme.LocalExtendedColors
import java.io.File

internal fun isJarArchive(item: FileNode): Boolean =
    !item.isFolder && item.name.endsWith(".jar", ignoreCase = true)

internal fun resolveItemKind(item: FileNode): ItemKind {
    if (item.isFolder) return ItemKind.FOLDER

    val fromPropOrMethod = runCatching {
        val prop = item::class.members.firstOrNull { it.name == "kind" }
        val raw = prop?.call(item)
        if (raw is ItemKind) raw else null
    }.getOrNull()
    if (fromPropOrMethod != null) return fromPropOrMethod

    val ext = item.name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif" -> ItemKind.IMAGE
        "mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v" -> ItemKind.VIDEO
        "mp3", "wav", "m4a", "aac", "ogg", "flac" -> ItemKind.AUDIO
        "txt", "md", "markdown", "json", "csv", "log", "xml", "html", "htm", "pdf", "epub", "doc", "docx" -> ItemKind.DOC
        "zip", "jar", "apk", "iso", "tar", "gz", "tgz", "7z", "rar" -> ItemKind.ARCHIVE
        else -> ItemKind.FILE
    }
}

@Composable
fun ItemTypeBadge(
    kind: ItemKind,
    modifier: Modifier = Modifier
) {
    val (bgColor, iconColor, icon) = kindStyle(kind)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = kind.name,
            tint = iconColor,
            modifier = Modifier.fillMaxSize(0.56f)
        )
    }
}

private fun kindStyle(kind: ItemKind): Triple<Color, Color, ImageVector> {
    return when (kind) {
        ItemKind.FOLDER -> Triple(Color(0xFFF59E0B).copy(alpha = 0.16f), Color(0xFFD97706), Icons.Outlined.Folder)
        ItemKind.IMAGE -> Triple(Color(0xFF10B981).copy(alpha = 0.16f), Color(0xFF059669), Icons.Outlined.Image)
        ItemKind.VIDEO -> Triple(Color(0xFF8B5CF6).copy(alpha = 0.16f), Color(0xFF7C3AED), Icons.Outlined.Movie)
        ItemKind.AUDIO -> Triple(Color(0xFFEC4899).copy(alpha = 0.16f), Color(0xFFDB2777), Icons.Outlined.MusicNote)
        ItemKind.DOC -> Triple(Color(0xFF3B82F6).copy(alpha = 0.16f), Color(0xFF2563EB), Icons.Outlined.Description)
        ItemKind.ARCHIVE -> Triple(Color(0xFFF97316).copy(alpha = 0.16f), Color(0xFFEA580C), Icons.Outlined.FolderZip)
        ItemKind.FILE -> Triple(Color(0xFF64748B).copy(alpha = 0.16f), Color(0xFF475569), Icons.Outlined.InsertDriveFile)
    }
}

private fun resolveFolderItemCount(item: FileNode): Int {
    val children = item.children
    if (!children.isNullOrEmpty()) return children.size

    val propCount = runCatching {
        val kClass = item::class
        val candidateNames = listOf("childCount", "itemCount", "fileCount", "childrenCount", "count")
        val prop = kClass.members.firstOrNull { it.name in candidateNames }
        val raw = prop?.call(item)
        when (raw) {
            is Int -> raw
            is Long -> raw.toInt()
            is Number -> raw.toInt()
            else -> null
        }
    }.getOrNull()
    if (propCount != null && propCount > 0) return propCount

    val rawPath = item.realFilePath?.trim().orEmpty()
    if (rawPath.isNotEmpty() && !rawPath.startsWith("content://")) {
        val dir = File(rawPath)
        if (dir.exists() && dir.isDirectory) {
            val list = runCatching { dir.list() }.getOrNull()
            if (list != null) return list.size
        }
    }

    return children?.size ?: 0
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListRowCard(
    item: FileNode,
    selected: Boolean = false,
    isSelected: Boolean = selected,
    showCheckbox: Boolean = true,
    showSize: Boolean = true,
    showMoreButton: Boolean = false,
    compact: Boolean = false,
    compactMode: Boolean = compact,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelect: () -> Unit = {},
    onMoreClick: () -> Unit = {},
    onEditClick: () -> Unit = onMoreClick,
    onRunJava: (FileNode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalExtendedColors.current
    val effectiveSelected = isSelected || selected
    val effectiveCompact = compactMode || compact
    val kind = remember(item) { resolveItemKind(item) }
    val isJar = remember(item) { isJarArchive(item) }
    val childCount = remember(item) {
        if (item.isFolder) resolveFolderItemCount(item) else 0
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (effectiveSelected) colors.accent.copy(alpha = 0.10f) else colors.surface,
        border = BorderStroke(
            width = if (effectiveSelected) 1.5.dp else 1.dp,
            color = if (effectiveSelected) colors.accent else colors.border
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (effectiveCompact) 7.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showCheckbox) {
                Checkbox(
                    checked = effectiveSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.size(22.dp)
                )
            }

            ItemTypeBadge(
                kind = kind,
                modifier = Modifier.size(if (effectiveCompact) 36.dp else 42.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.name,
                    fontSize = if (effectiveCompact) 13.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val metaText = buildString {
                    if (item.isFolder) {
                        append("$childCount mục")
                    } else if (showSize && item.size.isNotBlank()) {
                        append(item.size)
                    }
                    if (item.modified.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(item.modified)
                    }
                }
                if (metaText.isNotEmpty()) {
                    Text(
                        text = metaText,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isJar) {
                IconButton(
                    onClick = { onRunJava(item) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Chạy Java",
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (showMoreButton) {
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "Tùy chọn",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridTileCard(
    item: FileNode,
    selected: Boolean = false,
    isSelected: Boolean = selected,
    showCheckbox: Boolean = true,
    showSize: Boolean = true,
    showMoreButton: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelect: () -> Unit = {},
    onMoreClick: () -> Unit = {},
    onEditClick: () -> Unit = onMoreClick,
    onRunJava: (FileNode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalExtendedColors.current
    val effectiveSelected = isSelected || selected
    val kind = remember(item) { resolveItemKind(item) }
    val isJar = remember(item) { isJarArchive(item) }
    val childCount = remember(item) {
        if (item.isFolder) resolveFolderItemCount(item) else 0
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (effectiveSelected) colors.accent.copy(alpha = 0.10f) else colors.surface,
        border = BorderStroke(
            width = if (effectiveSelected) 1.5.dp else 1.dp,
            color = if (effectiveSelected) colors.accent else colors.border
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (showCheckbox) {
                    Checkbox(
                        checked = effectiveSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.size(20.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isJar) {
                        IconButton(
                            onClick = { onRunJava(item) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = "Chạy Java",
                                tint = colors.accent,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    if (showMoreButton) {
                        IconButton(
                            onClick = onEditClick,
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Tùy chọn",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            ItemTypeBadge(
                kind = kind,
                modifier = Modifier.size(48.dp)
            )

            Text(
                text = item.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            val sub = when {
                item.isFolder -> "$childCount mục"
                showSize && item.size.isNotBlank() -> item.size
                else -> item.modified
            }
            Text(
                text = sub,
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
