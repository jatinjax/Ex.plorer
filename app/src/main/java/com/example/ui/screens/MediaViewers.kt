package com.example.ui.screens

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import com.example.ui.theme.bottomBarSafeInsets
import com.example.ui.theme.topBarSafeInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.FileSystemEngine
import com.example.model.NodeRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun ImageViewerScreen(
    initialTitle: String,
    initialRef: NodeRef,
    siblingRefs: List<NodeRef>,
    engine: FileSystemEngine,
    autoSlideshow: Boolean = false,
    onShare: (NodeRef) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val startIdx = siblingRefs.indexOfFirst { it.stableId == initialRef.stableId }.coerceAtLeast(0)
    var currentIdx by remember { mutableIntStateOf(startIdx) }
    var isSlideshowPlaying by remember(autoSlideshow) { mutableStateOf(autoSlideshow && siblingRefs.size > 1) }
    val currentRef = siblingRefs.getOrElse(currentIdx) { initialRef }
    val currentTitle = remember(currentRef) {
        engine.resolveDisplayName(currentRef).ifBlank { initialTitle }
    }

    var scale by remember(currentRef) { mutableFloatStateOf(1f) }
    var offset by remember(currentRef) { mutableStateOf(Offset.Zero) }
    var imageModel by remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(isSlideshowPlaying, siblingRefs.size) {
        if (isSlideshowPlaying && siblingRefs.size > 1) {
            while (isSlideshowPlaying) {
                delay(3000L)
                currentIdx = (currentIdx + 1) % siblingRefs.size
            }
        }
    }

    val context = LocalContext.current
    LaunchedEffect(currentRef) {
        imageModel = when (currentRef) {
            is NodeRef.LocalFile -> File(currentRef.path)
            is NodeRef.MediaItem -> currentRef.contentUri
            is NodeRef.SafDoc -> engine.safHelper.buildDocumentUri(currentRef.treeUri, currentRef.documentId)
            is NodeRef.ZipArchive -> withContext(Dispatchers.IO) {
                val ext = currentTitle.substringAfterLast('.', "png").lowercase(Locale.ROOT).ifBlank { "png" }
                val tmp = File(context.cacheDir, "img_preview_${currentTitle.hashCode()}.$ext")
                engine.openInputStream(currentRef)?.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                tmp
            }
            else -> null
        }
    }

    Scaffold(
        containerColor = Color.Black,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = Color.Black.copy(alpha = 0.72f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topBarSafeInsets()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (siblingRefs.size > 1) {
                            Text(
                                text = "${currentIdx + 1} / ${siblingRefs.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }
                    if (siblingRefs.size > 1) {
                        IconButton(
                            onClick = { isSlideshowPlaying = !isSlideshowPlaying },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (isSlideshowPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isSlideshowPlaying) "Pause slideshow" else "Start slideshow",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(onClick = { onShare(currentRef) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Share, contentDescription = "Share image", tint = Color.White)
                    }
                }
            }
        },
        bottomBar = {
            if (siblingRefs.size > 1) {
                Surface(color = Color.Black.copy(alpha = 0.72f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bottomBarSafeInsets()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (currentIdx > 0) currentIdx-- },
                            enabled = currentIdx > 0,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous image",
                                tint = if (currentIdx > 0) Color.White else Color.Gray
                            )
                        }
                        Text(
                            text = "Pinch or double-tap to zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.75f)
                        )
                        IconButton(
                            onClick = { if (currentIdx < siblingRefs.lastIndex) currentIdx++ },
                            enabled = currentIdx < siblingRefs.lastIndex,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next image",
                                tint = if (currentIdx < siblingRefs.lastIndex) Color.White else Color.Gray
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pointerInput(currentRef) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        offset = if (nextScale > 1f) offset + pan else Offset.Zero
                    }
                }
                .pointerInput(currentRef) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = imageModel,
                contentDescription = currentTitle,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }
    }
}

@Composable
fun VideoPlayerScreen(
    title: String,
    nodeRef: NodeRef,
    engine: FileSystemEngine,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    var playableUri by remember { mutableStateOf<Uri?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var activeVideoView by remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeVideoView?.stopPlayback() }
            activeVideoView = null
        }
    }

    LaunchedEffect(nodeRef) {
        playbackError = null
        playableUri = when (nodeRef) {
            is NodeRef.LocalFile -> Uri.fromFile(File(nodeRef.path))
            is NodeRef.MediaItem -> Uri.parse(nodeRef.contentUri)
            is NodeRef.SafDoc -> engine.safHelper.buildDocumentUri(nodeRef.treeUri, nodeRef.documentId)
            is NodeRef.ZipArchive -> withContext(Dispatchers.IO) {
                val ext = title.substringAfterLast('.', "mp4").lowercase(Locale.ROOT).ifBlank { "mp4" }
                val tmp = File(context.cacheDir, "vid_preview_${title.hashCode()}.$ext")
                engine.openInputStream(nodeRef)?.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                Uri.fromFile(tmp)
            }
            else -> null
        }
    }

    Scaffold(
        containerColor = Color.Black,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = Color.Black.copy(alpha = 0.72f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .topBarSafeInsets()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close video", tint = Color.White)
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .bottomBarSafeInsets()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val uri = playableUri
            val err = playbackError
            if (err != null) {
                Text(err, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            } else if (uri != null) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            activeVideoView = this
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(uri)
                            setOnPreparedListener { it.start() }
                            setOnErrorListener { _, what, extra ->
                                playbackError = "Unable to play video (code $what/$extra)"
                                true
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
