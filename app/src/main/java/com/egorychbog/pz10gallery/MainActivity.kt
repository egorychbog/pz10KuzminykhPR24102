package com.egorychbog.pz10gallery

import android.app.Activity
import android.app.RecoverableSecurityException
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.util.Size
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GalleryTheme { GalleryScreen() } }
    }
}

data class MediaEntry(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val dateAdded: Long,
    val collection: Uri,
    val relativePath: String?,
    val mimeType: String?
) {
    val key: String get() = "${if (isVideo) "video" else "image"}-$id"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var mediaList by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var hasPermission by remember { mutableStateOf(hasMediaAccess(context)) }
    var selectedImage by remember { mutableStateOf<Uri?>(null) }
    var captureUri by remember { mutableStateOf<Uri?>(null) }

    fun refresh() {
        scope.launch {
            hasPermission = hasMediaAccess(context)
            if (hasPermission) mediaList = withContext(Dispatchers.IO) { loadMedia(context) }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refresh() }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { refresh() }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = captureUri
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    context.contentResolver.update(uri, ready, null, null)
                }
                refresh()
                Toast.makeText(context, "Медиафайл сохранён", Toast.LENGTH_SHORT).show()
            }
        } else if (uri != null) {
            scope.launch(Dispatchers.IO) { runCatching { context.contentResolver.delete(uri, null, null) } }
        }
        captureUri = null
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!hasMediaAccess(context)) permissionLauncher.launch(requiredMediaPermissions())
        else refresh()
    }

    val filtered = when (selectedTab) {
        1 -> mediaList.filterNot { it.isVideo }
        2 -> mediaList.filter { it.isVideo }
        else -> mediaList
    }

    fun startCamera(video: Boolean) {
        val uri = createCaptureUri(context, video)
        if (uri == null) {
            Toast.makeText(context, "Не удалось подготовить файл для камеры", Toast.LENGTH_LONG).show()
            return
        }
        val action = if (video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE
        val intent = Intent(action).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            clipData = android.content.ClipData.newRawUri("capture", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        captureUri = uri
        try {
            cameraLauncher.launch(intent)
        } catch (_: Exception) {
            captureUri = null
            context.contentResolver.delete(uri, null, null)
            Toast.makeText(context, "Не удалось открыть приложение камеры", Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Медиа-галерея", fontWeight = FontWeight.Bold)
                        Text("Фотографии и видео устройства", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, contentDescription = "Обновить") }
                    IconButton(onClick = { startCamera(false) }) { Icon(Icons.Default.PhotoCamera, contentDescription = "Сделать фото") }
                    IconButton(onClick = { startCamera(true) }) { Icon(Icons.Default.Videocam, contentDescription = "Снять видео") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                listOf("Все", "Фото", "Видео").forEachIndexed { index, label ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(label) })
                }
            }
            if (!hasPermission) {
                EmptyState(
                    title = "Нет доступа к медиафайлам",
                    message = "Разреши доступ к фотографиям и видео, чтобы открыть галерею.",
                    buttonText = "Предоставить доступ",
                    onClick = { permissionLauncher.launch(requiredMediaPermissions()) }
                )
            } else if (filtered.isEmpty()) {
                EmptyState(
                    title = "Здесь пока пусто",
                    message = "Сними фото или видео кнопками вверху либо добавь медиафайлы на устройство.",
                    buttonText = "Обновить галерею",
                    onClick = { refresh() }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.key }) { entry ->
                        MediaTile(
                            entry = entry,
                            onOpen = {
                                if (entry.isVideo) {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(entry.uri, "video/*")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        })
                                    }.onFailure { Toast.makeText(context, "Не удалось открыть видео", Toast.LENGTH_SHORT).show() }
                                } else selectedImage = entry.uri
                            },
                            onCopy = {
                                scope.launch {
                                    val ok = runCatching { copyMedia(context, entry) }.isSuccess
                                    Toast.makeText(context, if (ok) "Копия создана" else "Не удалось скопировать файл", Toast.LENGTH_SHORT).show()
                                    if (ok) refresh()
                                }
                            },
                            onDelete = {
                                try {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(entry.uri))
                                        deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
                                    } else {
                                        context.contentResolver.delete(entry.uri, null, null)
                                        refresh()
                                    }
                                } catch (security: RecoverableSecurityException) {
                                    deleteLauncher.launch(IntentSenderRequest.Builder(security.userAction.actionIntent.intentSender).build())
                                } catch (error: Exception) {
                                    Toast.makeText(context, "Не удалось удалить файл", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    selectedImage?.let { uri ->
        Dialog(
            onDismissRequest = { selectedImage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF171A22)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Просмотр фотографии", color = Color.White, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { selectedImage = null }) { Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = Color.White) }
                    }
                    AsyncImage(
                        model = uri,
                        contentDescription = "Фотография в полном размере",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).clip(RoundedCornerShape(16.dp)),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyState(title: String, message: String, buttonText: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        Button(onClick = onClick) { Text(buttonText) }
    }
}

@Composable
private fun MediaTile(entry: MediaEntry, onOpen: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(16.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clickable(onClick = onOpen)) {
            if (entry.isVideo) {
                val context = LocalContext.current
                val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = entry.uri) {
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.loadThumbnail(entry.uri, Size(480, 480), CancellationSignal())
                        }.getOrNull()
                    }
                }
                if (thumbnail != null) {
                    Image(bitmap = thumbnail!!.asImageBitmap(), contentDescription = entry.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.fillMaxSize().background(Color(0xFF293044)), contentAlignment = Alignment.Center) {
                        Text("▶", color = Color.White, fontSize = 34.sp)
                    }
                }
            } else {
                AsyncImage(
                    model = entry.uri,
                    contentDescription = entry.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            if (entry.isVideo) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomStart).padding(7.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp)
                ) { Text("▶ ВИДЕО", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Действия", tint = Color.White)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Создать копию") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        onClick = { menuExpanded = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text("Удалить") },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
        Text(
            text = entry.name,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun requiredMediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        android.Manifest.permission.READ_MEDIA_IMAGES,
        android.Manifest.permission.READ_MEDIA_VIDEO,
        android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        android.Manifest.permission.READ_MEDIA_IMAGES,
        android.Manifest.permission.READ_MEDIA_VIDEO
    )
    else -> arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun hasMediaAccess(context: Context): Boolean {
    val permissions = if (Build.VERSION.SDK_INT >= 34) {
        listOf(
            android.Manifest.permission.READ_MEDIA_IMAGES,
            android.Manifest.permission.READ_MEDIA_VIDEO,
            android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
    } else if (Build.VERSION.SDK_INT >= 33) {
        listOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO)
    } else listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
    return permissions.any { ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
}

private suspend fun loadMedia(context: Context): List<MediaEntry> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val result = mutableListOf<MediaEntry>()
    val collections = listOf(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false,
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true
    )
    collections.forEach { (collection, isVideo) ->
        try {
            val projection = mutableListOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.MIME_TYPE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) projection.add(MediaStore.MediaColumns.RELATIVE_PATH)
            resolver.query(
                collection,
                projection.toTypedArray(),
                null,
                null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val mimeColumn = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val pathColumn = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    result.add(
                        MediaEntry(
                            id = id,
                            uri = Uri.withAppendedPath(collection, id.toString()),
                            name = cursor.getString(nameColumn) ?: "Медиафайл",
                            isVideo = isVideo,
                            dateAdded = cursor.getLong(dateColumn),
                            collection = collection,
                            relativePath = if (pathColumn >= 0) cursor.getString(pathColumn) else null,
                            mimeType = if (mimeColumn >= 0) cursor.getString(mimeColumn) else null
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            // Android 14+ may grant access only to selected media or to one media type.
        }
    }
    result.sortedByDescending { it.dateAdded }
}

private fun createCaptureUri(context: Context, video: Boolean): Uri? {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "${if (video) "VID" else "IMG"}_${System.currentTimeMillis()}.${if (video) "mp4" else "jpg"}")
        put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
        put(MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/StudentGallery" else "Pictures/StudentGallery")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    return runCatching { context.contentResolver.insert(collection, values) }.getOrNull()
}

private suspend fun copyMedia(context: Context, entry: MediaEntry) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        val dot = entry.name.lastIndexOf('.')
        val base = if (dot > 0) entry.name.substring(0, dot) else entry.name
        val ext = if (dot > 0) entry.name.substring(dot) else ""
        put(MediaStore.MediaColumns.DISPLAY_NAME, "${base}_copy_${System.currentTimeMillis()}$ext")
        put(MediaStore.MediaColumns.MIME_TYPE, entry.mimeType ?: if (entry.isVideo) "video/mp4" else "image/jpeg")
        entry.relativePath?.let { put(MediaStore.MediaColumns.RELATIVE_PATH, it) }
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val target = resolver.insert(entry.collection, values) ?: error("Не удалось создать файл")
    try {
        val input = resolver.openInputStream(entry.uri) ?: error("Не удалось прочитать оригинал")
        val output = resolver.openOutputStream(target) ?: error("Не удалось записать копию")
        input.use { source -> output.use { destination -> source.copyTo(destination) } }
        resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (error: Exception) {
        runCatching { resolver.delete(target, null, null) }
        throw error
    }
}
