package com.example.vlcultimatepro

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

private val AmberAccent = Color(0xFFFF9F0A)
private val AmberDeep = Color(0xFFFF6A00)
private val GlassBg = Color(0xFF12141E).copy(alpha = 0.68f)
private val GlassBorder = Color.White.copy(alpha = 0.22f)

enum class AspectMode(val label: String, val resizeMode: Int, val contentScale: ContentScale) {
    FIT("FIT", AspectRatioFrameLayout.RESIZE_MODE_FIT, ContentScale.Fit),
    STRETCH("STRETCH", AspectRatioFrameLayout.RESIZE_MODE_FILL, ContentScale.FillBounds),
    ZOOM("ZOOM", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, ContentScale.Crop)
}

data class FilterSettings(
    val brightness: Float = 100f,
    val contrast: Float = 100f,
    val saturate: Float = 100f,
    val hue: Float = 0f,
    val sepia: Float = 0f,
    val gamma: Float = 100f,
    val temp: Float = 0f,
    val vignette: Float = 0f
)

private val FilterPresets = listOf(
    Triple("normal", "طبيعي", FilterSettings()),
    Triple("cinematic", "سينمائي دافئ", FilterSettings(brightness = 105f, contrast = 120f, saturate = 125f, sepia = 15f, temp = 18f)),
    Triple("noir", "سينما نوار", FilterSettings(contrast = 150f, saturate = 0f, sepia = 5f)),
    Triple("cyberpunk", "سايبربانك", FilterSettings(brightness = 110f, contrast = 125f, saturate = 175f, hue = 320f)),
    Triple("cool", "بارد", FilterSettings(brightness = 95f, contrast = 105f, saturate = 85f, hue = 190f, temp = -25f)),
    Triple("vintage", "فنتج", FilterSettings(brightness = 90f, contrast = 95f, saturate = 75f, hue = 15f, sepia = 45f, vignette = 30f)),
    Triple("hdr", "HDR واقعي", FilterSettings(contrast = 125f, saturate = 130f, gamma = 115f)),
    Triple("vivid", "ألوان نابضة", FilterSettings(brightness = 102f, contrast = 110f, saturate = 155f, temp = 5f)),
    Triple("night", "تفتيح الليل", FilterSettings(brightness = 112f, contrast = 110f, saturate = 110f, gamma = 145f)),
    Triple("warm", "دافئ ذهبي", FilterSettings(brightness = 102f, contrast = 108f, saturate = 115f, temp = 35f, vignette = 25f))
)

fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

fun buildColorMatrix(f: FilterSettings): ColorMatrix {
    val cm = ColorMatrix()
    val bScale = f.brightness / 100f
    val cScale = f.contrast / 100f
    val cOffset = (-0.5f * cScale + 0.5f) * 255f

    // Brightness + Contrast
    cm.timesAssign(
        ColorMatrix(
            floatArrayOf(
                cScale * bScale, 0f, 0f, 0f, cOffset,
                0f, cScale * bScale, 0f, 0f, cOffset,
                0f, 0f, cScale * bScale, 0f, cOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )

    // Saturation
    val sat = ColorMatrix()
    sat.setToSaturation(f.saturate / 100f)
    cm.timesAssign(sat)

    // Temperature
    val t = f.temp / 100f
    if (abs(t) > 0.001f) {
        val rMult = 1f + t * 0.22f
        val bMult = 1f - t * 0.22f
        cm.timesAssign(
            ColorMatrix(
                floatArrayOf(
                    rMult, 0f, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, bMult, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    // Gamma approximation
    val g = f.gamma / 100f
    if (abs(g - 1f) > 0.01f) {
        val gScale = g.pow(0.45f)
        cm.timesAssign(
            ColorMatrix(
                floatArrayOf(
                    gScale, 0f, 0f, 0f, 0f,
                    0f, gScale, 0f, 0f, 0f,
                    0f, 0f, gScale, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    return cm
}

class MainActivity : ComponentActivity() {
    private var pipEnterHandler: (() -> Unit)? = null

    fun registerPipHandler(handler: () -> Unit) {
        pipEnterHandler = handler
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AmberAccent,
                    secondary = AmberDeep,
                    background = Color(0xFF07070C),
                    surface = Color(0xFF12141E)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black
                ) {
                    VlcUltimateProScreen(
                        onRegisterPip = { fn -> registerPipHandler(fn) }
                    )
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pipEnterHandler?.invoke()
        }
    }
}

@Composable
fun VlcUltimateProScreen(onRegisterPip: ((() -> Unit) -> Unit)? = null) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var urlInput by remember {
        mutableStateOf("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4")
    }
    var videoLinks by remember { mutableStateOf<List<String>>(emptyList()) }
    var hasVideo by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedPositionMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }

    var uiHidden by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockHint by remember { mutableStateOf(false) }
    var isDirectorMode by remember { mutableStateOf(false) }
    var showFiltersPanel by remember { mutableStateOf(false) }
    var isComparingOriginal by remember { mutableStateOf(false) }

    var aspectIndex by remember { mutableIntStateOf(0) }
    val aspectMode = AspectMode.entries[aspectIndex]
    var isFullscreen by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(1f) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    // A-B loop state
    var showAbBar by remember { mutableStateOf(false) }
    var abStartMs by remember { mutableStateOf<Long?>(null) }
    var abEndMs by remember { mutableStateOf<Long?>(null) }

    // Filters
    var filters by remember { mutableStateOf(FilterSettings()) }
    var activePresetKey by remember { mutableStateOf("normal") }

    // Gesture hint & notification toast
    var hintText by remember { mutableStateOf<String?>(null) }
    var hintIcon by remember { mutableStateOf(Icons.Rounded.Info) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }

    fun showToast(msg: String) {
        toastMessage = msg
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3200L)
            toastMessage = null
        }
    }

    LaunchedEffect(hintText) {
        if (hintText != null) {
            delay(850L)
            hintText = null
        }
    }

    LaunchedEffect(showUnlockHint) {
        if (showUnlockHint) {
            delay(2500L)
            showUnlockHint = false
        }
    }

    // Fetch remote playlist links like the HTML version
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val conn = URL("https://raw.githubusercontent.com/Aminoxdag/My-links/refs/heads/main/cytube_links.txt")
                    .openConnection() as HttpURLConnection
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                if (conn.responseCode == 200) {
                    val lines = conn.inputStream.bufferedReader().readLines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    withContext(Dispatchers.Main) {
                        videoLinks = lines
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    fun applyFullscreenMode(enable: Boolean) {
        isFullscreen = enable
        val win = activity?.window ?: return
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        if (enable) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
            val ratioNum = videoAspectRatio.coerceIn(0.42f, 2.38f)
            val rational = Rational((ratioNum * 1000).toInt(), 1000)
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(rational)
                .build()
            activity.enterPictureInPictureMode(params)
        }
    }

    LaunchedEffect(isPlaying, hasVideo) {
        onRegisterPip?.invoke {
            if (hasVideo && isPlaying) {
                enterPipMode()
            }
        }
        val win = activity?.window
        if (isPlaying) {
            win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun playUri(uri: Uri, label: String? = null) {
        abStartMs = null
        abEndMs = null
        hasVideo = true
        isBuffering = true
        if (label != null) {
            urlInput = label
        }
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        if (!isLocked && !isDirectorMode) {
            uiHidden = false
        }
    }

    fun playFromInput() {
        val raw = urlInput.trim()
        if (raw.isEmpty() || raw.startsWith("ملف محلي:")) return
        val finalUrl = if (raw.startsWith("http://") || raw.startsWith("https://")) {
            raw
        } else {
            "https://$raw"
        }
        playUri(Uri.parse(finalUrl), finalUrl)
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "فيديو محلي"
            playUri(it, "ملف محلي: $name")
            showToast("تم تحميل الملف وتشغيله بنجاح")
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    hasVideo = true
                } else if (playbackState == Player.STATE_ENDED) {
                    if (!isLooping) {
                        isPlaying = false
                        if (!isLocked && !isDirectorMode) uiHidden = false
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspectRatio = videoSize.width.toFloat() / videoSize.height.toFloat()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isBuffering = false
                showToast("تعذّر تشغيل الفيديو. تحقق من الرابط أو صيغة الملف.")
            }
        }
        exoPlayer.addListener(listener)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                        (activity?.isInPictureInPictureMode == true)
                    if (!inPip) {
                        exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_DESTROY -> exoPlayer.release()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            exoPlayer.removeListener(listener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    // Progress + A-B loop tick
    LaunchedEffect(exoPlayer, isSeeking, abStartMs, abEndMs) {
        while (true) {
            if (!isSeeking) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                currentPositionMs = pos
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
                bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)

                val a = abStartMs
                val b = abEndMs
                if (a != null && b != null && b > a && exoPlayer.isPlaying && pos >= b - 80L) {
                    exoPlayer.seekTo(a)
                }
            }
            delay(120L)
        }
    }

    val filteredSearchResults = remember(urlInput, videoLinks) {
        val q = urlInput.trim().lowercase(Locale.US)
        if (q.isEmpty() || q.startsWith("http") || q.startsWith("ملف محلي:")) {
            emptyList()
        } else {
            videoLinks.filter { it.lowercase(Locale.US).contains(q) }.take(15)
        }
    }

    val activeFilterMatrix = remember(filters, isComparingOriginal) {
        if (isComparingOriginal) ColorMatrix() else buildColorMatrix(filters)
    }
    val vignetteAlpha = remember(filters.vignette, isComparingOriginal) {
        if (isComparingOriginal) 0f else (filters.vignette / 100f * 0.85f).coerceIn(0f, 0.9f)
    }

    fun captureFrame() {
        val pv = playerViewRef
        val surfaceView = pv?.videoSurfaceView as? SurfaceView
        if (!hasVideo || surfaceView == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            showToast("شغّل الفيديو أولاً لالتقاط صورة")
            return
        }
        val w = surfaceView.width
        val h = surfaceView.height
        if (w <= 0 || h <= 0) {
            showToast("تعذّر التقاط الإطار حالياً")
            return
        }
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(surfaceView, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
                                ?: context.cacheDir
                            val file = File(dir, "VLC_Snap_${System.currentTimeMillis()}.png")
                            FileOutputStream(file).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                            }
                            withContext(Dispatchers.Main) {
                                showToast("تم حفظ اللقطة: ${file.name}")
                            }
                        } catch (_: Exception) {
                            withContext(Dispatchers.Main) {
                                showToast("تعذّر حفظ الصورة")
                            }
                        }
                    }
                } else {
                    showToast("تعذّر التقاط الإطار من هذا المصدر")
                }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        } catch (_: Exception) {
            showToast("تعذّر التقاط الإطار")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Aurora ambient backdrop when no video is active
        if (!hasVideo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF1D1536), Color(0xFF07070C))
                        )
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(340.dp)
                        .offset(x = (-60).dp, y = (-50).dp)
                        .background(
                            Brush.radialGradient(
                                listOf(AmberAccent.copy(alpha = 0.35f), Color.Transparent)
                            ),
                            CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(320.dp)
                        .align(Alignment.BottomEnd)
                        .offset(x = 60.dp, y = 60.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF6E50FF).copy(alpha = 0.38f), Color.Transparent)
                            ),
                            CircleShape
                        )
                )
            }
        }

        // Video player view
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = aspectMode.resizeMode
                    playerViewRef = this
                }
            },
            update = { pv ->
                pv.player = exoPlayer
                pv.resizeMode = aspectMode.resizeMode
                playerViewRef = pv
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    colorFilter = ColorFilter.colorMatrix(activeFilterMatrix)
                }
        )

        // Vignette overlay
        if (vignetteAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = vignetteAlpha)),
                            radius = 1200f
                        )
                    )
            )
        }

        // Empty state card
        if (!hasVideo) {
            Surface(
                shape = RoundedCornerShape(36.dp),
                color = GlassBg,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 360.dp)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = AmberAccent,
                        modifier = Modifier.size(54.dp)
                    )
                    Text(
                        text = "VLC Ultimate Pro",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "الصق رابط فيديو أو ابحث بالاسم، أو افتح ملفاً من جهازك",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }
        }

        // Gesture layer (tap to toggle UI, double tap left/right to seek, horizontal drag seek, vertical drag brightness/volume)
        if (!isLocked) {
            var dragStartX by remember { mutableFloatStateOf(0f) }
            var dragStartY by remember { mutableFloatStateOf(0f) }
            var dragStartPosMs by remember { mutableLongStateOf(0L) }
            var dragStartBri by remember { mutableFloatStateOf(100f) }
            var dragStartVol by remember { mutableFloatStateOf(1f) }
            var gestureMode by remember { mutableStateOf<String?>(null) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(hasVideo, isDirectorMode, showFiltersPanel, isLocked) {
                        detectTapGestures(
                            onTap = {
                                showSpeedMenu = false
                                if (showFiltersPanel) {
                                    showFiltersPanel = false
                                } else if (!isDirectorMode) {
                                    uiHidden = !uiHidden
                                }
                            },
                            onDoubleTap = { offset ->
                                if (!hasVideo) return@detectTapGestures
                                val w = size.width.toFloat()
                                if (offset.x < w * 0.35f) {
                                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    hintIcon = Icons.Rounded.Replay10
                                    hintText = "−10s"
                                } else if (offset.x > w * 0.65f) {
                                    val maxD = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxD)
                                    exoPlayer.seekTo(target)
                                    hintIcon = Icons.Rounded.Forward10
                                    hintText = "+10s"
                                } else {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                            }
                        )
                    }
                    .pointerInput(hasVideo) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                if (!hasVideo || exoPlayer.duration <= 0L) return@detectHorizontalDragGestures
                                gestureMode = "seek"
                                dragStartX = offset.x
                                dragStartPosMs = exoPlayer.currentPosition
                                isSeeking = true
                            },
                            onDragEnd = {
                                if (gestureMode == "seek") {
                                    isSeeking = false
                                    gestureMode = null
                                }
                            },
                            onDragCancel = {
                                if (gestureMode == "seek") {
                                    isSeeking = false
                                    gestureMode = null
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                if (gestureMode != "seek" || exoPlayer.duration <= 0L) return@detectHorizontalDragGestures
                                change.consume()
                                val deltaX = change.position.x - dragStartX
                                val deltaSec = ((deltaX / max(size.width.toFloat(), 1f)) * 90f).toLong()
                                val target = (dragStartPosMs + deltaSec * 1000L)
                                    .coerceIn(0L, exoPlayer.duration)
                                currentPositionMs = target
                                exoPlayer.seekTo(target)
                                val sign = if (deltaSec >= 0) "+" else ""
                                hintIcon = if (deltaSec >= 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind
                                hintText = "${formatDuration(target)} ($sign${deltaSec}s)"
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                val isLeft = offset.x < size.width / 2f
                                gestureMode = if (isLeft) "bri" else "vol"
                                dragStartY = offset.y
                                dragStartBri = filters.brightness
                                dragStartVol = volume
                            },
                            onDragEnd = { gestureMode = null },
                            onDragCancel = { gestureMode = null },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val deltaY = dragStartY - change.position.y
                                val h = max(size.height.toFloat(), 1f)
                                if (gestureMode == "bri") {
                                    val nextBri = (dragStartBri + (deltaY / h) * 140f).coerceIn(50f, 200f)
                                    filters = filters.copy(brightness = nextBri)
                                    activePresetKey = ""
                                    hintIcon = Icons.Rounded.Brightness6
                                    hintText = "${nextBri.toInt()}%"
                                } else if (gestureMode == "vol") {
                                    val nextVol = (dragStartVol + (deltaY / h) * 1.2f).coerceIn(0f, 1f)
                                    volume = nextVol
                                    isMuted = false
                                    exoPlayer.volume = nextVol
                                    hintIcon = Icons.Rounded.VolumeUp
                                    hintText = "${(nextVol * 100).toInt()}%"
                                }
                            }
                        )
                    }
            )
        }

        // Lock shield
        if (isLocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { showUnlockHint = true }
            )
            if (showUnlockHint) {
                Surface(
                    shape = CircleShape,
                    color = GlassBg,
                    border = BorderStroke(1.dp, AmberAccent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 36.dp)
                        .clickable {
                            isLocked = false
                            showUnlockHint = false
                            uiHidden = false
                            showToast("تم فك قفل الشاشة")
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = AmberAccent)
                        Text("فك القفل", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }

        // Buffering spinner
        if (isBuffering) {
            Surface(
                shape = CircleShape,
                color = GlassBg,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.Center)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = AmberAccent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
        }

        // Center gesture hint pill
        hintText?.let { txt ->
            Surface(
                shape = CircleShape,
                color = GlassBg,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-40).dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(hintIcon, contentDescription = null, tint = AmberAccent, modifier = Modifier.size(20.dp))
                    Text(txt, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                }
            }
        }

        // Top toast notification
        toastMessage?.let { msg ->
            Surface(
                shape = CircleShape,
                color = GlassBg,
                border = BorderStroke(1.dp, AmberAccent.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 112.dp, start = 16.dp, end = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = AmberAccent, modifier = Modifier.size(18.dp))
                    Text(msg, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Director mode floating bar
        if (isDirectorMode && !isLocked) {
            Surface(
                shape = CircleShape,
                color = GlassBg,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = {
                        exoPlayer.pause()
                        exoPlayer.seekTo((exoPlayer.currentPosition - 40L).coerceAtLeast(0L))
                    }) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "الإطار السابق", tint = Color.White)
                    }
                    FilledIconButton(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = AmberAccent)
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "تشغيل / إيقاف",
                            tint = Color.Black
                        )
                    }
                    IconButton(onClick = { captureFrame() }) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = "لقطة", tint = AmberAccent)
                    }
                    IconButton(onClick = {
                        exoPlayer.pause()
                        val maxD = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                        exoPlayer.seekTo((exoPlayer.currentPosition + 40L).coerceAtMost(maxD))
                    }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "الإطار التالي", tint = Color.White)
                    }
                    IconButton(onClick = {
                        isDirectorMode = false
                        uiHidden = false
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "خروج من وضع المخرج", tint = Color.White)
                    }
                }
            }
        }

        // Main Glass UI
        AnimatedVisibility(
            visible = !uiHidden && !isLocked && !isDirectorMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top bar: URL + local file + filters + play + secondary controls
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = GlassBg,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = { galleryLauncher.launch("video/*") },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.FileUpload,
                                    contentDescription = "رفع فيديو من الجهاز",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = { showFiltersPanel = !showFiltersPanel },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    contentDescription = "الفلاتر والألوان",
                                    tint = if (showFiltersPanel) AmberAccent else Color.White
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(Color.White.copy(alpha = 0.2f))
                            )
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        "ابحث أو الصق رابط الفيديو...",
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    cursorColor = AmberAccent
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            FilledIconButton(
                                onClick = { playFromInput() },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = AmberAccent,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "تشغيل")
                            }
                        }
                    }

                    // Search suggestions dropdown
                    if (filteredSearchResults.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF141722).copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                        ) {
                            LazyColumn {
                                items(filteredSearchResults) { link ->
                                    val cleanTitle = URLDecoder.decode(
                                        link.substringAfterLast('/'),
                                        "UTF-8"
                                    ).replace('_', ' ')
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { playUri(Uri.parse(link), link) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Movie,
                                            contentDescription = null,
                                            tint = AmberAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = cleanTitle,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Subrow: Aspect ratio + A-B + Director + Lock
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = GlassBg,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier.clickable {
                                aspectIndex = (aspectIndex + 1) % AspectMode.entries.size
                                showToast("وضع العرض: ${AspectMode.entries[aspectIndex].label}")
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AspectRatio,
                                    contentDescription = null,
                                    tint = AmberAccent,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "وضع العرض: ${aspectMode.label}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = if (showAbBar || abEndMs != null) AmberAccent.copy(alpha = 0.28f) else GlassBg,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable { showAbBar = !showAbBar }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("A-B", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = GlassBg,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable {
                                        isDirectorMode = true
                                        showFiltersPanel = false
                                        showToast("وضع المخرج — للخروج اضغط زر الإغلاق")
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.MovieFilter, contentDescription = "وضع المخرج", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = GlassBg,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable {
                                        isLocked = true
                                        uiHidden = true
                                        showFiltersPanel = false
                                        showToast("الشاشة مقفلة — المس الشاشة لإظهار زر فك القفل")
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = "قفل الشاشة", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }

                // Bottom dock: A-B bar + Seek bar + Transport + Speed/Mute/Loop/Snap/PiP/Fullscreen
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showAbBar) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = GlassBg,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        if (!hasVideo) {
                                            showToast("شغّل الفيديو أولاً")
                                            return@FilledTonalButton
                                        }
                                        val now = exoPlayer.currentPosition.coerceAtLeast(0L)
                                        abStartMs = now
                                        if (abEndMs != null && abEndMs!! <= now + 300L) abEndMs = null
                                        showToast("بداية المقطع: ${formatDuration(now)}")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        "A: ${abStartMs?.let { formatDuration(it) } ?: "--:--"}",
                                        fontSize = 12.sp
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        val a = abStartMs
                                        val now = exoPlayer.currentPosition.coerceAtLeast(0L)
                                        if (a == null) {
                                            showToast("حدد نقطة البداية A أولاً")
                                            return@FilledTonalButton
                                        }
                                        if (now <= a + 300L) {
                                            showToast("نقطة النهاية يجب أن تكون بعد البداية")
                                            return@FilledTonalButton
                                        }
                                        abEndMs = now
                                        exoPlayer.seekTo(a)
                                        exoPlayer.play()
                                        showToast("تم تفعيل تكرار المقطع A-B")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        "B: ${abEndMs?.let { formatDuration(it) } ?: "--:--"}",
                                        fontSize = 12.sp
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        abStartMs = null
                                        abEndMs = null
                                        showToast("تم إلغاء تكرار المقطع")
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "مسح A-B", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(30.dp),
                        color = GlassBg,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatDuration(currentPositionMs),
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = formatDuration(durationMs),
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            val progressFraction = if (durationMs > 0L) {
                                (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }

                            Slider(
                                value = progressFraction,
                                onValueChange = { frac ->
                                    if (durationMs > 0L) {
                                        isSeeking = true
                                        currentPositionMs = (frac * durationMs).toLong()
                                    }
                                },
                                onValueChangeFinished = {
                                    if (durationMs > 0L) {
                                        exoPlayer.seekTo(currentPositionMs)
                                    }
                                    isSeeking = false
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = AmberAccent,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                                ),
                                modifier = Modifier.height(28.dp)
                            )

                            // Transport buttons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = {
                                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                }) {
                                    Icon(Icons.Rounded.Replay10, contentDescription = "رجوع 10 ثوانٍ", tint = Color.White, modifier = Modifier.size(28.dp))
                                }

                                IconButton(onClick = {
                                    exoPlayer.pause()
                                    exoPlayer.seekTo((exoPlayer.currentPosition - 40L).coerceAtLeast(0L))
                                }) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "الإطار السابق", tint = Color.White, modifier = Modifier.size(26.dp))
                                }

                                FilledIconButton(
                                    onClick = {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    },
                                    shape = CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = AmberAccent,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Icon(
                                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = "تشغيل / إيقاف",
                                        modifier = Modifier.size(30.dp)
                                    )
                                }

                                IconButton(onClick = {
                                    exoPlayer.pause()
                                    val maxD = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    exoPlayer.seekTo((exoPlayer.currentPosition + 40L).coerceAtMost(maxD))
                                }) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "الإطار التالي", tint = Color.White, modifier = Modifier.size(26.dp))
                                }

                                IconButton(onClick = {
                                    val maxD = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxD)
                                    exoPlayer.seekTo(target)
                                }) {
                                    Icon(Icons.Rounded.Forward10, contentDescription = "تقديم 10 ثوانٍ", tint = Color.White, modifier = Modifier.size(28.dp))
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Secondary action row: Speed, Mute, Loop, Snapshot, PiP, Fullscreen
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f),
                                        modifier = Modifier.clickable { showSpeedMenu = !showSpeedMenu }
                                    ) {
                                        Text(
                                            text = "${String.format(Locale.US, "%.2f", playbackSpeed).trimEnd('0').trimEnd('.')}×",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showSpeedMenu,
                                        onDismissRequest = { showSpeedMenu = false }
                                    ) {
                                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { spd ->
                                            DropdownMenuItem(
                                                text = { Text("${spd}×") },
                                                onClick = {
                                                    playbackSpeed = spd
                                                    exoPlayer.playbackSpeed = spd
                                                    showSpeedMenu = false
                                                }
                                            )
                                        }
                                    }
                                }

                                IconButton(onClick = {
                                    isMuted = !isMuted
                                    exoPlayer.volume = if (isMuted) 0f else volume
                                }) {
                                    Icon(
                                        if (isMuted || volume <= 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                        contentDescription = "كتم الصوت",
                                        tint = Color.White
                                    )
                                }

                                IconButton(onClick = {
                                    isLooping = !isLooping
                                    exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                    showToast(if (isLooping) "التكرار: مفعّل" else "التكرار: متوقف")
                                }) {
                                    Icon(
                                        Icons.Rounded.Repeat,
                                        contentDescription = "تكرار",
                                        tint = if (isLooping) AmberAccent else Color.White
                                    )
                                }

                                IconButton(onClick = { captureFrame() }) {
                                    Icon(
                                        Icons.Rounded.PhotoCamera,
                                        contentDescription = "التقاط صورة",
                                        tint = AmberAccent
                                    )
                                }

                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    IconButton(onClick = { enterPipMode() }) {
                                        Icon(
                                            Icons.Rounded.PictureInPictureAlt,
                                            contentDescription = "صورة داخل صورة",
                                            tint = Color.White
                                        )
                                    }
                                }

                                IconButton(onClick = { applyFullscreenMode(!isFullscreen) }) {
                                    Icon(
                                        if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = "ملء الشاشة",
                                        tint = if (isFullscreen) AmberAccent else Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Filters & Color Grading drawer
        AnimatedVisibility(
            visible = showFiltersPanel && !isLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(12.dp)
                .widthIn(max = 360.dp)
                .fillMaxHeight(0.84f)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xFF10131D).copy(alpha = 0.94f),
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = AmberAccent)
                            Text("تعديل الألوان والفلاتر", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                        }
                        IconButton(onClick = { showFiltersPanel = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                        }
                    }

                    // Presets row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterPresets.forEach { (key, title, preset) ->
                            val selected = activePresetKey == key
                            Surface(
                                shape = CircleShape,
                                color = if (selected) AmberAccent else Color.White.copy(alpha = 0.1f),
                                modifier = Modifier.clickable {
                                    activePresetKey = key
                                    filters = preset
                                }
                            ) {
                                Text(
                                    text = title,
                                    color = if (selected) Color.Black else Color.White,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterSliderItem("السطوع (Brightness)", filters.brightness, 50f..200f, "%") {
                            activePresetKey = ""
                            filters = filters.copy(brightness = it)
                        }
                        FilterSliderItem("التباين (Contrast)", filters.contrast, 50f..200f, "%") {
                            activePresetKey = ""
                            filters = filters.copy(contrast = it)
                        }
                        FilterSliderItem("تشبع الألوان (Saturation)", filters.saturate, 0f..200f, "%") {
                            activePresetKey = ""
                            filters = filters.copy(saturate = it)
                        }
                        FilterSliderItem("حرارة اللون (Temp)", filters.temp, -100f..100f, "") {
                            activePresetKey = ""
                            filters = filters.copy(temp = it)
                        }
                        FilterSliderItem("جاما (Gamma)", filters.gamma, 50f..200f, "%") {
                            activePresetKey = ""
                            filters = filters.copy(gamma = it)
                        }
                        FilterSliderItem("تأثير عتيق (Sepia)", filters.sepia, 0f..100f, "%") {
                            activePresetKey = ""
                            filters = filters.copy(sepia = it)
                        }
                        FilterSliderItem("تظليل الحواف (Vignette)", filters.vignette, 0f..100f, "%") {
                            activePresetKey = ""
                            filters = filters.copy(vignette = it)
                        }
                    }

                    // Compare original button
                    Surface(
                        shape = CircleShape,
                        color = AmberAccent.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, AmberAccent.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        isComparingOriginal = true
                                        tryAwaitRelease()
                                        isComparingOriginal = false
                                    }
                                )
                            }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("اضغط مطولاً لمقارنة الأصل", color = Color(0xFFFFD9A0), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }

                    // Reset button
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                activePresetKey = "normal"
                                filters = FilterSettings()
                                showToast("تمت إعادة ضبط كافة الفلاتر والألوان")
                            }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("إعادة ضبط كافة الفلاتر والألوان", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSliderItem(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            Text(
                text = "${value.toInt()}$suffix",
                color = Color(0xFFFFC46B),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = AmberAccent,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            ),
            modifier = Modifier.height(26.dp)
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
