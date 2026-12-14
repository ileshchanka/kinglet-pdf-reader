package com.example.pdfreader

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

class MainActivity : ComponentActivity() {

    /** PDF, пришедший извне через «Открыть с помощью». */
    private var incomingUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // В полноэкранном режиме рисуем и в области выреза камеры.
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (savedInstanceState == null) incomingUri = intent.pdfUri()

        setContent {
            AppTheme {
                App(incomingUri = incomingUri, onIncomingConsumed = { incomingUri = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.pdfUri()?.let { incomingUri = it }
    }

    private fun Intent?.pdfUri(): Uri? = if (this?.action == Intent.ACTION_VIEW) data else null
}

@Composable
private fun App(incomingUri: Uri?, onIncomingConsumed: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val thumbnails = remember { Thumbnails(context) }
    var grid by remember { mutableStateOf(prefs.recentGrid) }
    var openUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    // Ридер всегда тёмный, главный экран — в системной теме.
    SystemBarsEffect(dark = openUri != null || isSystemInDarkTheme())

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            // Обычно «Открыть с помощью» даёт временный доступ, но если источник разрешает постоянный —
            // берём его, тогда файл откроется из недавних и после перезапуска.
            runCatching {
                context.contentResolver.takePersistableUriPermission(incomingUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            openUri = incomingUri
            onIncomingConsumed()
        }
    }
    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            error = null
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Сохраняем доступ, чтобы «Продолжить чтение» работало после перезапуска.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            openUri = uri
        }
    }

    val uri = openUri
    if (uri == null) {
        var recent by remember { mutableStateOf(loadRecent(prefs)) }
        // Файлы, к которым пропал доступ, из недавних уже не открыть — убираем их.
        LaunchedEffect(Unit) {
            val lost = withContext(Dispatchers.IO) { context.urisWithLostAccess(recent.map { it.file.uri }) }
            if (lost.isNotEmpty()) {
                lost.forEach(prefs::removeRecent)
                recent = loadRecent(prefs)
            }
        }
        // Миниатюры убранных, вытесненных и не открывшихся файлов больше не нужны.
        LaunchedEffect(recent) { thumbnails.retain(recent.map { it.file.uri }) }
        HomeScreen(
            recent = recent,
            grid = grid,
            thumbnails = thumbnails,
            snackbar = snackbar,
            onOpen = { picker.launch(arrayOf("application/pdf")) },
            onToggleGrid = {
                grid = !grid
                prefs.recentGrid = grid
            },
            onOpenRecent = { openUri = it.uri },
            onRemoveRecent = { file ->
                prefs.removeRecent(file.uri)
                recent = loadRecent(prefs)
            },
            onClearRecent = {
                prefs.clearRecent()
                recent = loadRecent(prefs)
            },
        )
    } else {
        ReaderScreen(
            uri = uri,
            prefs = prefs,
            thumbnails = thumbnails,
            onClose = { openUri = null },
            onError = { message ->
                // Файл удалён или доступ потерян — убираем его из недавних.
                prefs.removeRecent(uri)
                error = message
                openUri = null
            },
        )
    }
}

private fun loadRecent(prefs: Prefs): List<RecentEntry> =
    prefs.recentFiles().map { RecentEntry(it, prefs.page(it.uri)) }

/**
 * Подложка системных панелей и цвет их значков. enableEdgeToEdge() в onCreate учитывает тему только
 * на момент запуска, а при её смене Activity не пересоздаётся (uiMode в configChanges), поэтому стиль
 * задаётся заново при каждом изменении. Ридеру нужен тёмный стиль целиком, а не одни светлые значки:
 * на Android 8–9 под ними иначе осталась бы белая подложка навигационной панели.
 */
@Composable
private fun SystemBarsEffect(dark: Boolean) {
    val activity = LocalContext.current.findActivity() as ComponentActivity
    DisposableEffect(activity, dark) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
        )
        onDispose {}
    }
}

/** Подложки навигационной панели, как у enableEdgeToEdge() по умолчанию (там, где система не рисует свою). */
private val LIGHT_SCRIM = Color.argb(0xe6, 0xff, 0xff, 0xff)
private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/**
 * Файлы, к которым у приложения больше нет доступа. Так бывает с файлами из «Открыть с помощью»
 * (Telegram, Gmail, «Загрузки»): их доступ временный, и система отзывает его при обновлении приложения,
 * перезагрузке, принудительной остановке или закрытии задачи. Удалённое приложение-источник даёт то же самое.
 * Файл, который просто пропал или временно недоступен (облако без сети), сюда не попадает.
 */
private fun Context.urisWithLostAccess(uris: List<Uri>): List<Uri> {
    // Постоянный доступ от системного выбора файла не отзывается. Такие файлы не открываем зря:
    // они могут лежать в облаке.
    val persisted = contentResolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(HashSet()) { it.uri }
    return uris.filter { it !in persisted && hasLostAccess(it) }
}

private fun Context.hasLostAccess(uri: Uri): Boolean = when (uri.scheme) {
    ContentResolver.SCHEME_FILE -> uri.path?.let { !File(it).canRead() } ?: true
    ContentResolver.SCHEME_CONTENT -> try {
        contentResolver.openFileDescriptor(uri, "r")?.close()
        false
    } catch (e: SecurityException) {
        true // нет разрешения на защищённый провайдер (например, «Загрузки»)
    } catch (e: FileNotFoundException) {
        providerUnavailable(uri)
    } catch (e: Exception) {
        false
    }
    else -> false
}

/** Провайдер не виден приложению: временное разрешение отозвано или приложение-источник удалено. */
private fun Context.providerUnavailable(uri: Uri): Boolean = try {
    val client = contentResolver.acquireUnstableContentProviderClient(uri)
    client?.close()
    client == null
} catch (e: SecurityException) {
    true
}

fun Context.findActivity(): Activity {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    error("Activity not found")
}
