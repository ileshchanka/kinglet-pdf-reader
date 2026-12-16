package com.example.pdfreader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Недавний файл вместе с сохранённой страницей (0-based). */
data class RecentEntry(val file: RecentFile, val page: Int)

/** Минимальная ширина плитки в сетке: на телефоне получается три колонки. */
private val GRID_CELL_MIN_WIDTH = 96.dp

/** Пропорции ячейки под миниатюру (ширина / высота), как у листа A4. */
private const val THUMB_CELL_ASPECT = 0.7071f

private val ThumbShape = RoundedCornerShape(6.dp)

/** Скругление плитки логотипа в процентах стороны; как TILE_CORNER_PERCENT в design/kinglet_icons.py. */
private const val LOGO_CORNER_PERCENT = 24

private val LogoShape = RoundedCornerShape(percent = LOGO_CORNER_PERCENT)

/** Отступ шапки от краёв экрана, одинаковый во всех видах: иначе кнопка «Открыть PDF» меняет ширину. */
private val HEADER_PADDING = 24.dp

/** Боковой отступ сетки; шапка внутри неё добирает остальное до [HEADER_PADDING]. */
private val GRID_PADDING = 16.dp

@Composable
fun HomeScreen(
    recent: List<RecentEntry>,
    grid: Boolean,
    thumbnails: Thumbnails,
    snackbar: SnackbarHostState,
    onOpen: () -> Unit,
    onToggleGrid: () -> Unit,
    onOpenRecent: (RecentFile) -> Unit,
    onRemoveRecent: (RecentFile) -> Unit,
    onClearRecent: () -> Unit,
) {
    // Убрать файл из недавних или очистить историю — только после подтверждения.
    var pendingRemove by remember { mutableStateOf<RecentFile?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    pendingRemove?.let { file ->
        ConfirmDialog(
            title = stringResource(R.string.remove_recent_title),
            text = stringResource(R.string.remove_recent_message, file.name),
            confirm = stringResource(R.string.remove),
            onConfirm = { onRemoveRecent(file) },
            onDismiss = { pendingRemove = null },
        )
    }
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.clear_history_title),
            text = stringResource(R.string.clear_history_message),
            confirm = stringResource(R.string.clear),
            onConfirm = onClearRecent,
            onDismiss = { confirmClear = false },
        )
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        if (recent.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(HEADER_PADDING),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Header(onOpen)
            }
        } else if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(GRID_CELL_MIN_WIDTH),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = GRID_PADDING, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HeaderItem(onOpen, horizontalPadding = HEADER_PADDING - GRID_PADDING)
                }
                // Отступы заголовка подобраны так, чтобы кнопка вида не сдвигалась при переключении.
                item(span = { GridItemSpan(maxLineSpan) }) {
                    RecentTitle(
                        grid = true,
                        onToggleGrid = onToggleGrid,
                        onClear = { confirmClear = true },
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                items(recent, key = { it.file.uri.toString() }) { entry ->
                    RecentTile(
                        entry = entry,
                        thumbnails = thumbnails,
                        onClick = { onOpenRecent(entry.file) },
                        onRemove = { pendingRemove = entry.file },
                        modifier = Modifier.animateItem().padding(bottom = 16.dp),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    HeaderItem(onOpen, horizontalPadding = HEADER_PADDING)
                }
                item {
                    RecentTitle(
                        grid = false,
                        onToggleGrid = onToggleGrid,
                        onClear = { confirmClear = true },
                        modifier = Modifier.widthIn(max = 600.dp).padding(horizontal = 16.dp),
                    )
                }
                items(recent, key = { it.file.uri.toString() }) { entry ->
                    RecentRow(
                        entry = entry,
                        onClick = { onOpenRecent(entry.file) },
                        onRemove = { pendingRemove = entry.file },
                        modifier = Modifier.animateItem().widthIn(max = 600.dp),
                    )
                }
            }
        }
    }
}

/** Логотип и название в стиле серии Kinglet одной строкой: плитка иконки, имя серии и приложение цветом бренда. */
@Composable
private fun Header(onOpen: () -> Unit) {
    // Два простых Text, а не один с AnnotatedString: текст со стилями включает в Compose отдельный путь
    // отрисовки, и APK вырастает примерно на 9 КБ.
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Плитка нарисована со скруглением LOGO_CORNER_PERCENT, тень повторяет ту же форму.
        Logo(Modifier.size(40.dp).shadow(3.dp, LogoShape))
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.brand_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.product_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            // При крупном шрифте переносится эта часть, а плитка и «Kinglet» остаются на месте.
            modifier = Modifier.weight(1f, fill = false),
        )
    }
    Spacer(Modifier.height(24.dp))
    Button(onClick = onOpen, modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp)) {
        Icon(Icons.Filled.FolderOpen, contentDescription = null)
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.open_pdf))
    }
}

/**
 * Плитка логотипа — платформенный VectorDrawable. painterResource добавил бы в APK XML-парсер векторов Compose
 * (около 20 КБ): материальные иконки собраны в коде и его не используют.
 */
@Composable
private fun Logo(modifier: Modifier) {
    val context = LocalContext.current
    val drawable = remember(context) { checkNotNull(context.getDrawable(R.drawable.kinglet_logo)) }
    Box(
        modifier.drawBehind {
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawable.draw(drawContext.canvas.nativeCanvas)
        },
    )
}

/** Шапка над списком недавних файлов. */
@Composable
private fun HeaderItem(onOpen: () -> Unit, horizontalPadding: Dp) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Header(onOpen)
        Spacer(Modifier.height(24.dp))
    }
}

/** Заголовок «Недавние» с кнопками «Очистить» и переключения вида: список ↔ сетка миниатюр. */
@Composable
private fun RecentTitle(grid: Boolean, onToggleGrid: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.recent),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear) {
            Text(stringResource(R.string.clear))
        }
        IconButton(onClick = onToggleGrid) {
            if (grid) {
                Icon(Icons.AutoMirrored.Filled.ViewList, contentDescription = stringResource(R.string.view_as_list))
            } else {
                Icon(Icons.Filled.GridView, contentDescription = stringResource(R.string.view_as_grid))
            }
        }
    }
}

/** Подтверждение необратимого действия; кнопка подтверждения — цветом ошибки. */
@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun recentProgress(entry: RecentEntry): String {
    val pageCount = entry.file.pageCount
    return if (pageCount > 0) stringResource(R.string.recent_progress, entry.page + 1, pageCount)
    else stringResource(R.string.recent_progress_unknown, entry.page + 1)
}

@Composable
private fun RecentRow(entry: RecentEntry, onClick: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        leadingContent = {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        headlineContent = { Text(entry.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(recentProgress(entry)) },
        trailingContent = {
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove_from_recent))
            }
        },
    )
}

/** Плитка сетки: миниатюра первой страницы, имя файла и прогресс чтения. */
@Composable
private fun RecentTile(
    entry: RecentEntry,
    thumbnails: Thumbnails,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uri = entry.file.uri
    var thumbnail by remember(uri) { mutableStateOf<ImageBitmap?>(thumbnails.peek(uri)?.asImageBitmap()) }
    LaunchedEffect(uri) {
        if (thumbnail == null) thumbnails.load(uri)?.let { thumbnail = it.asImageBitmap() }
    }

    Column(modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick)) {
        // Ячейки одинаковые, а страница внутри — в своих пропорциях.
        Box(Modifier.fillMaxWidth().aspectRatio(THUMB_CELL_ASPECT), contentAlignment = Alignment.Center) {
            val image = thumbnail
            Box(
                Modifier
                    .then(
                        if (image != null) Modifier.aspectRatio(image.width.toFloat() / image.height)
                        else Modifier.fillMaxSize()
                    )
                    .clip(ThumbShape)
                    .background(if (image != null) Color.White else MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, ThumbShape),
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.FillBounds,
                    )
                } else {
                    Icon(
                        Icons.Filled.Description,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                RemoveBadge(onRemove, Modifier.align(Alignment.TopEnd))
            }
        }
        Text(
            entry.file.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp),
        )
        Text(
            recentProgress(entry),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** Крестик в углу миниатюры — убрать файл из недавних. */
@Composable
private fun RemoveBadge(onRemove: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onRemove),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(22.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.remove_from_recent),
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
