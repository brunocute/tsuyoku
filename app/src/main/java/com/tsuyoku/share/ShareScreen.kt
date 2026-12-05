package com.tsuyoku.share

import androidx.compose.foundation.clickable
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tsuyoku.AppContainer
import com.tsuyoku.appContainer
import com.tsuyoku.data.ActivityKind
import com.tsuyoku.data.Badges
import com.tsuyoku.data.ExerciseType
import com.tsuyoku.data.Goals
import com.tsuyoku.data.ItemKind
import com.tsuyoku.data.WorkoutStats
import com.tsuyoku.data.plan
import com.tsuyoku.ui.badges.BadgeCenter
import com.tsuyoku.ui.components.LogoPaths
import com.tsuyoku.ui.components.Notices
import com.tsuyoku.ui.components.PrimaryButton
import com.tsuyoku.ui.components.ScreenScaffold
import com.tsuyoku.ui.components.SecondaryButton
import com.tsuyoku.ui.settings.ToggleButton
import com.tsuyoku.ui.theme.TsuyokuColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** Opens a share route from anywhere (provided by AppNav). */
val LocalOpenShare = androidx.compose.runtime.staticCompositionLocalOf<(String) -> Unit> { {} }

/** Routes into the share screen (item 10). */
object ShareRoutes {
    const val ROUTE = "share/{kind}/{arg}"
    fun run(id: String) = "share/run/$id"
    fun workout(type: ExerciseType, day: LocalDate) = "share/workout/${type.name}_${day.toEpochDay()}"
    fun week(day: LocalDate) = "share/week/${day.toEpochDay()}"
    fun badge(id: String) = "share/badge/$id"

    /** Back from [workout]'s argument; type names have underscores, so split at the last one. */
    fun parseWorkout(arg: String): Pair<ExerciseType, LocalDate>? {
        val type = runCatching { ExerciseType.valueOf(arg.substringBeforeLast('_')) }.getOrNull() ?: return null
        val day = arg.substringAfterLast('_', "").toLongOrNull()?.let(LocalDate::ofEpochDay) ?: return null
        return type to day
    }
}

/** Builds a card from the app's real data; null when the thing to share no longer exists. */
object ShareBuild {
    fun lifetime(c: AppContainer): Lifetime {
        val sessions = c.workouts.log.value.sessions
        val runs = c.runs.log.value.runs
        val statuses = BadgeCenter.statuses(c)
        val days = (sessions.filter { it.reps > 0 }.map { WorkoutStats.localDate(it.startedAtMs) } + runs.map { WorkoutStats.localDate(it.startedAtMs) }).toSortedSet()
        val plan = c.settings.state.value.plan
        // Best streak ever: rest days in the timetable don't break it.
        var best = 0; var cur = 0; var prev: LocalDate? = null
        days.forEach { d ->
            var gapOk = prev != null
            var x = prev?.plusDays(1)
            while (gapOk && x != null && x.isBefore(d)) { if (!plan.isRest(x)) gapOk = false; x = x.plusDays(1) }
            cur = if (gapOk) cur + 1 else 1
            best = maxOf(best, cur); prev = d
        }
        return Lifetime(sessions.filter { !it.type.seconds }.sumOf { it.reps }, runs.sumOf { it.distanceM } / 1000, best, statuses.count { it.earned })
    }

    private fun place(c: AppContainer): Pair<Double, Double>? =
        c.settings.state.value.weatherPlace?.let { it.lat to it.lon } ?: c.weather.cached()?.let { it.lat to it.lon }

    fun card(c: AppContainer, kind: String, arg: String): ShareCard? {
        val life = lifetime(c)
        val settings = c.settings.state.value
        return when (kind) {
            "run" -> {
                val all = c.runs.log.value.runs
                val run = all.firstOrNull { it.id == arg } ?: return null
                val day = WorkoutStats.localDate(run.startedAtMs)
                val item = when (run.kind) { ActivityKind.WALK -> ItemKind.WALK; ActivityKind.BRISK_WALK -> ItemKind.BRISK_WALK; ActivityKind.RUN -> ItemKind.RUN }
                val target = settings.plan.blocksOn(day).flatMap { it.items }.filter { it.kind == item }.mapNotNull { it.target }.takeIf { it.isNotEmpty() }?.sum()?.toDouble()
                ShareCards.forRun(run, all, target, life)
            }
            "workout" -> {
                val (type, day) = ShareRoutes.parseWorkout(arg) ?: return null
                val sessions = c.workouts.log.value.sessions
                if (sessions.none { it.type == type && it.reps > 0 && WorkoutStats.localDate(it.startedAtMs) == day }) return null
                ShareCards.forWorkout(type, day, sessions, Goals.daily(type, settings, null, day), life, place(c))
            }
            "week" -> {
                val day = arg.toLongOrNull()?.let(LocalDate::ofEpochDay) ?: return null
                ShareCards.forWeek(day, c.workouts.log.value.sessions, c.runs.log.value.runs, settings.plan::isRest, life, place(c))
            }
            "badge" -> {
                if (Badges.def(arg) == null) return null
                val s = BadgeCenter.statuses(c).firstOrNull { it.def.id == arg && it.earned } ?: return null
                ShareCards.forBadge(s, life, place(c))
            }
            else -> null
        }
    }
}

/** Renders cards to bitmaps: the same drawing as the preview, at any scale. */
internal class CardRenderer(context: Context) {
    private val measurer = TextMeasurer(createFontFamilyResolver(context), Density(1f), LayoutDirection.Ltr)
    private val painter = CardPainter(measurer, LogoPaths.path(LogoPaths.FULL))

    fun render(card: ShareCard, style: ShareStyle, size: ShareSize, photo: ImageBitmap?, scale: Float = 1f): ImageBitmap {
        val w = (size.w * scale).toInt(); val h = (size.h * scale).toInt()
        val img = ImageBitmap(w, h, ImageBitmapConfig.Argb8888, hasAlpha = true)
        val canvas = androidx.compose.ui.graphics.Canvas(img)
        canvas.scale(scale, scale)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, canvas, Size(size.w.toFloat(), size.h.toFloat())) {
            with(painter) { paint(card, style, photo) }
        }
        return img
    }
}

/** Writing the image out: a private cache file for the share sheet, or the phone's Pictures. */
internal object ShareFiles {
    private fun dir(context: Context) = File(context.cacheDir, "share")

    fun forShare(context: Context, name: String, img: ImageBitmap): Uri {
        val d = dir(context)
        // Only the latest card is kept; older ones are cleared each time.
        d.listFiles()?.forEach { it.delete() }
        d.mkdirs()
        val f = File(d, name)
        f.outputStream().use { img.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }

    /** Saves to Pictures/Tsuyoku; returns where, for the notice. */
    fun save(context: Context, name: String, img: ImageBitmap): String {
        val bmp = img.asAndroidBitmap()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Tsuyoku")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val r = context.contentResolver
            val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("Couldn't create the image")
            try {
                r.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: error("Couldn't write the image")
                values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
                r.update(uri, values, null, null)
            } catch (e: Exception) {
                r.delete(uri, null, null); throw e
            }
            return "Saved to Pictures/Tsuyoku"
        }
        // Android 8 and 9: the app's own Pictures folder, which needs no permission.
        val d = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Tsuyoku").apply { mkdirs() }
        File(d, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "Saved to the app's Pictures folder"
    }

    /** A picked photo, scaled down to at most [max] px on its long side. */
    fun loadPhoto(context: Context, uri: Uri, max: Int = 2160): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        // Respect the photo's rotation.
        val rot = context.contentResolver.openInputStream(uri)?.use { s ->
            when (android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
            }
        } ?: 0f
        if (rot != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(rot) }, true)
        bmp.asImageBitmap()
    }.getOrNull()
}

/**
 * Share cards (item 10): swipe through the styles of the same real numbers, pick 9:16, 4:5 or
 * 1:1, then share or save. Nothing leaves the phone unless you share it; a picked photo is only
 * drawn into the image.
 */
@Composable
fun ShareScreen(kind: String, arg: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val c = context.appContainer
    val scope = rememberCoroutineScope()
    var card by remember { mutableStateOf<ShareCard?>(null) }
    var missing by remember { mutableStateOf(false) }
    LaunchedEffect(kind, arg) {
        val built = withContext(Dispatchers.Default) { ShareBuild.card(c, kind, arg) }
        card = built; missing = built == null
    }
    val renderer = remember { CardRenderer(context.applicationContext) }
    var sizeName by rememberSaveable { mutableStateOf(ShareSize.STORY.name) }
    // UX.md A11: no location by default. The route (and the place the sky is drawn for) only with this on.
    var showRoute by rememberSaveable { mutableStateOf(false) }
    val size = ShareSize.valueOf(sizeName)
    val styles = ShareStyle.shown(com.tsuyoku.ui.eggs.Eggs.retro)
    val pager = rememberPagerState { styles.size }
    var photo by remember { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { photo = withContext(Dispatchers.IO) { ShareFiles.loadPhoto(context, uri) } ?: run { Notices.show("Couldn't open that photo"); null } }
    }
    // Previews at half size, a few kept at a time.
    val previews = remember { mutableStateMapOf<String, ImageBitmap>() }
    val style = styles[pager.currentPage.coerceIn(0, styles.lastIndex)]

    ScreenScaffold(title = "Share", onBack = onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val built = card
            if (built == null) {
                Text(if (missing) "This isn't in your history any more." else "", color = TsuyokuColors.White, modifier = Modifier.padding(top = 24.dp))
                return@Column
            }
            val cd = if (showRoute) built else built.copy(route = emptyList(), lat = null, lon = null)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShareSize.entries.forEach { s ->
                    ToggleButton(s.label, selected = s == size, modifier = Modifier.weight(1f), description = "Size ${s.label}") { sizeName = s.name }
                }
            }
            if (built.hasRoute) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (showRoute) "The route shows where you went." else "Route hidden: the card shows no location.",
                    style = MaterialTheme.typography.bodySmall, color = TsuyokuColors.Muted, modifier = Modifier.weight(1f))
                ToggleButton(if (showRoute) "Route on" else "Show route", selected = showRoute, description = "Show the route on the card") { showRoute = !showRoute }
            }
            HorizontalPager(
                pager, Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
                contentPadding = PaddingValues(horizontal = 28.dp), pageSpacing = 14.dp,
            ) { page ->
                val st = styles[page]
                val key = previewKey(st, size, photo) + "/$showRoute"
                val have = previews[key] != null
                // Re-runs whenever this page has no preview (also after it was dropped from the cache).
                LaunchedEffect(key, cd, have) {
                    if (!have) {
                        val img = withContext(Dispatchers.Default) { renderer.render(cd, st, size, photo, 0.5f) }
                        // Keep the pages around the one on screen; drop the rest.
                        val keep = (pager.currentPage - 1..pager.currentPage + 1).mapNotNull { styles.getOrNull(it) }.map { previewKey(it, size, photo) + "/$showRoute" }.toSet() + key
                        previews.keys.filter { it !in keep }.forEach { previews.remove(it) }
                        previews[key] = img
                    }
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.aspectRatio(size.w.toFloat() / size.h).clip(RoundedCornerShape(18.dp))
                            .semantics { contentDescription = "${st.label} card preview" },
                    ) {
                        if (st == ShareStyle.STICKER) Checkerboard()
                        previews[key]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                }
            }
            // The style's name and where you are in the ten.
            val labelTaps = remember { com.tsuyoku.ui.eggs.TapCounter(7, 3_000) }
            val labelView = androidx.compose.ui.platform.LocalView.current
            Text(style.label, style = MaterialTheme.typography.titleMedium, color = TsuyokuColors.White,
                modifier = Modifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {
                    if (!com.tsuyoku.ui.eggs.Eggs.retro && labelTaps.tap(System.currentTimeMillis())) {
                        com.tsuyoku.ui.eggs.Eggs.unlockRetro()
                        com.tsuyoku.ui.components.Haptics.play(labelView, com.tsuyoku.ui.components.HapticKind.SUCCESS)
                    }
                })
            Row(Modifier.padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(styles.size) { i ->
                    Box(Modifier.size(if (i == pager.currentPage) 8.dp else 6.dp).clip(CircleShape).background(if (i == pager.currentPage) TsuyokuColors.Lime else Color.White.copy(alpha = 0.35f)))
                }
            }
            if (style == ShareStyle.PHOTO) SecondaryButton(if (photo == null) "Choose a photo" else "Change photo", onClick = {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, height = 44.dp, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
            val ready = !busy && (style != ShareStyle.PHOTO || photo != null)
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Save", enabled = ready, onClick = {
                    busy = true
                    scope.launch {
                        val msg = withContext(Dispatchers.Default) {
                            runCatching { ShareFiles.save(context, ShareCards.fileName(cd, style, size), renderer.render(cd, style, size, photo)) }.getOrElse { "Couldn't save the image" }
                        }
                        busy = false; Notices.show(msg)
                    }
                }, modifier = Modifier.weight(1f), height = 54.dp)
                PrimaryButton("Share", enabled = ready, onClick = {
                    busy = true
                    scope.launch {
                        val uri = withContext(Dispatchers.Default) {
                            runCatching { ShareFiles.forShare(context, ShareCards.fileName(cd, style, size), renderer.render(cd, style, size, photo)) }.getOrNull()
                        }
                        busy = false
                        if (uri == null) { Notices.show("Couldn't make the image"); return@launch }
                        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }
                        context.startActivity(Intent.createChooser(send, "Share ${cd.title.lowercase()}"))
                    }
                }, modifier = Modifier.weight(2f))
            }
        }
    }
}

private fun previewKey(st: ShareStyle, size: ShareSize, photo: ImageBitmap?) = "${st.name}/${size.name}/${photo?.let { System.identityHashCode(it) }}"

/** Grey squares behind the transparent sticker, so you can see what's see-through. */
@Composable
private fun Checkerboard() = Canvas(Modifier.fillMaxSize()) {
    val cell = 14.dp.toPx()
    drawRect(Color(0xFF8A8AA0))
    var y = 0f; var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) 0f else cell
        while (x < size.width) { drawRect(Color(0xFFB4B4C8), Offset(x, y), Size(cell, cell)); x += 2 * cell }
        y += cell; row++
    }
}
