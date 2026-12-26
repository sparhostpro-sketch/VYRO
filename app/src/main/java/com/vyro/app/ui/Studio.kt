@file:OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)

package com.vyro.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Spannable
import android.text.SpannableString
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Movie
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import com.google.common.collect.ImmutableList
import com.vyro.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

data class ClipState(val uri: String, val durationMs: Long, val startMs: Long, val endMs: Long, val speed: Float = 1f)

@Serializable data class ClipDto(val uri: String, val durationMs: Long, val startMs: Long, val endMs: Long, val speed: Float)
@Serializable data class DraftDto(
    val id: String, val caption: String, val privacy: String, val clips: List<ClipDto>, val lines: String, val lineSec: Float,
    val colorIdx: Int, val posIdx: Int, val filterIdx: Int, val sticker: String, val stickerPos: Int, val music: String?, val mute: Boolean
)

object Drafts {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("vyro_drafts_${Api.userId}", Context.MODE_PRIVATE)
    fun list(ctx: Context): List<DraftDto> = try { Api.json.decodeFromString(prefs(ctx).getString("d", "[]") ?: "[]") } catch (e: Exception) { emptyList() }
    fun save(ctx: Context, d: DraftDto) {
        val l = list(ctx).filter { it.id != d.id } + d
        prefs(ctx).edit().putString("d", Api.json.encodeToString(l)).apply()
    }
    fun delete(ctx: Context, id: String) {
        prefs(ctx).edit().putString("d", Api.json.encodeToString(list(ctx).filter { it.id != id })).apply()
    }
}

val TEXT_COLORS = listOf(0xFFFFFFFFL, 0xFFFFC857L, 0xFFFF4D6DL, 0xFF22D3EEL, 0xFFD946EFL).map { it.toInt() }
val FILTER_NAMES = listOf("بدون", "أبيض وأسود", "دافئ", "بارد", "تباين", "ألوان زاهية")
val POS_NAMES = listOf("فوق", "منتصف", "تحت")
val STICKERS = listOf("🔥", "😍", "👑", "💜", "😂", "🎉")
val STICKER_POS = listOf("أعلى اليمين", "أعلى اليسار", "المنتصف", "أسفل اليمين")

class StudioState(val draftId: String = UUID.randomUUID().toString()) {
    val clips = mutableStateListOf<ClipState>()
    var sel by mutableIntStateOf(0)
    var lines by mutableStateOf("")
    var lineSec by mutableFloatStateOf(2f)
    var colorIdx by mutableIntStateOf(0)
    var posIdx by mutableIntStateOf(2)
    var filterIdx by mutableIntStateOf(0)
    var sticker by mutableStateOf("")
    var stickerPos by mutableIntStateOf(0)
    var music by mutableStateOf<String?>(null)
    var mute by mutableStateOf(false)
    var caption by mutableStateOf("")
    var privacy by mutableStateOf("public")

    fun toDraft() = DraftDto(
        draftId, caption, privacy, clips.map { ClipDto(it.uri, it.durationMs, it.startMs, it.endMs, it.speed) },
        lines, lineSec, colorIdx, posIdx, filterIdx, sticker, stickerPos, music, mute
    )

    companion object {
        fun from(d: DraftDto) = StudioState(d.id).also { s ->
            s.caption = d.caption; s.privacy = d.privacy; s.lines = d.lines; s.lineSec = d.lineSec
            s.colorIdx = d.colorIdx; s.posIdx = d.posIdx; s.filterIdx = d.filterIdx
            s.sticker = d.sticker; s.stickerPos = d.stickerPos; s.music = d.music; s.mute = d.mute
            d.clips.forEach { s.clips.add(ClipState(it.uri, it.durationMs, it.startMs, it.endMs, it.speed)) }
        }
    }
}

fun mediaDuration(ctx: Context, uri: Uri): Long = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(ctx, uri)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    r.release(); d
} catch (e: Exception) { 0L }

fun frameAt(f: File, us: Long): Bitmap? = try {
    val r = MediaMetadataRetriever()
    r.setDataSource(f.absolutePath)
    val b = r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    r.release(); b
} catch (e: Exception) { null }

/** جمل بتظهر واحدة ورا التانية مع تلاشي ناعم. */
class SentenceOverlay(
    private val lines: List<String>, private val perLineUs: Long, private val color: Int, private val anchorY: Float
) : TextOverlay() {
    private fun idx(t: Long) = (t / perLineUs).toInt().coerceIn(0, lines.size - 1)

    override fun getText(presentationTimeUs: Long): SpannableString {
        val txt = lines.subList(0, idx(presentationTimeUs) + 1).joinToString("\n")
        val sp = SpannableString(txt)
        sp.setSpan(ForegroundColorSpan(color), 0, txt.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(AbsoluteSizeSpan(34, true), 0, txt.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(StyleSpan(Typeface.BOLD), 0, txt.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sp
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val within = presentationTimeUs - idx(presentationTimeUs) * perLineUs
        val alpha = if (presentationTimeUs >= lines.size * perLineUs) 1f else (within / 300_000f).coerceIn(0f, 1f)
        return OverlaySettings.Builder()
            .setBackgroundFrameAnchor(0f, anchorY)
            .setOverlayFrameAnchor(0f, 0f)
            .setAlphaScale(alpha)
            .build()
    }
}

private fun buildGlobalEffects(st: StudioState): List<Effect> {
    val fx = mutableListOf<Effect>()
    when (st.filterIdx) {
        1 -> fx.add(RgbFilter.createGrayscaleFilter())
        2 -> fx.add(RgbAdjustment.Builder().setRedScale(1.15f).setBlueScale(0.85f).build())
        3 -> fx.add(RgbAdjustment.Builder().setRedScale(0.85f).setBlueScale(1.15f).build())
        4 -> fx.add(Contrast(0.35f))
        5 -> fx.add(HslAdjustment.Builder().adjustSaturation(35f).build())
    }
    val overlays = mutableListOf<TextureOverlay>()
    val lines = st.lines.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isNotEmpty()) {
        val y = when (st.posIdx) { 0 -> 0.7f; 1 -> 0f; else -> -0.7f }
        overlays.add(SentenceOverlay(lines, (st.lineSec * 1_000_000f).toLong(), TEXT_COLORS[st.colorIdx], y))
    }
    if (st.sticker.isNotEmpty()) {
        val sp = SpannableString(st.sticker)
        sp.setSpan(AbsoluteSizeSpan(96, true), 0, sp.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        val (x, y) = when (st.stickerPos) { 0 -> 0.7f to 0.7f; 1 -> -0.7f to 0.7f; 2 -> 0f to 0f; else -> 0.7f to -0.7f }
        overlays.add(TextOverlay.createStaticTextOverlay(sp, OverlaySettings.Builder().setBackgroundFrameAnchor(x, y).build()))
    }
    if (overlays.isNotEmpty()) fx.add(OverlayEffect(ImmutableList.copyOf(overlays)))
    return fx
}

fun startExport(ctx: Context, st: StudioState, out: File, onOk: () -> Unit, onFail: (String) -> Unit) {
    val items = st.clips.map { c ->
        val mi = MediaItem.Builder().setUri(c.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()
            ).build()
        val audio = mutableListOf<AudioProcessor>()
        val video = mutableListOf<Effect>()
        if (c.speed != 1f) {
            audio.add(SonicAudioProcessor().apply { setSpeed(c.speed) })
            video.add(SpeedChangeEffect(c.speed))
        }
        EditedMediaItem.Builder(mi).setEffects(Effects(audio, video)).setRemoveAudio(st.mute).build()
    }
    val totalMs = st.clips.sumOf { ((it.endMs - it.startMs) / it.speed).toLong() }
    val sequences = mutableListOf(EditedMediaItemSequence(items))
    st.music?.let { m ->
        val mi = MediaItem.Builder().setUri(m)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(0).setEndPositionMs(totalMs).build())
            .build()
        sequences.add(EditedMediaItemSequence(listOf(EditedMediaItem.Builder(mi).setRemoveVideo(true).build())))
    }
    val comp = Composition.Builder(sequences).setEffects(Effects(emptyList(), buildGlobalEffects(st))).build()
    Transformer.Builder(ctx)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) { onOk() }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                onFail(exportException.message ?: "فشل التصدير")
            }
        })
        .build()
        .start(comp, out.absolutePath)
}

@Composable
fun StudioScreen(st: StudioState, onExit: () -> Unit, onPublished: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var stage by remember { mutableIntStateOf(0) }
    var outFile by remember { mutableStateOf<File?>(null) }

    when (stage) {
        1 -> { StateScreen(Icons.Filled.Movie, "جاري تجهيز الفيديو", "ممكن ياخد دقيقة حسب الطول. متقفلش التطبيق"); return }
        2 -> { PublishStage(st, outFile!!, { stage = 0 }, onPublished); return }
    }

    val exo = remember { ExoPlayer.Builder(ctx).build().apply { repeatMode = Player.REPEAT_MODE_ONE } }
    DisposableEffect(Unit) { onDispose { exo.release() } }
    val clip = st.clips.getOrNull(st.sel)
    LaunchedEffect(clip?.uri, clip?.startMs, clip?.endMs, clip?.speed) {
        val c = clip ?: return@LaunchedEffect
        exo.setMediaItem(
            MediaItem.Builder().setUri(c.uri)
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.startMs).setEndPositionMs(c.endMs).build()).build()
        )
        exo.setPlaybackSpeed(c.speed)
        exo.prepare(); exo.playWhenReady = true
    }

    val addClip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            persistRead(ctx, u)
            val d = mediaDuration(ctx, u)
            if (d <= 0) toast(ctx, "مش قادر أقرأ الفيديو ده") else { st.clips.add(ClipState(u.toString(), d, 0, d)); st.sel = st.clips.size - 1 }
        }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { persistRead(ctx, u); st.music = u.toString() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onExit) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("استوديو VYRO", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        AndroidView(
            factory = { c -> PlayerView(c).apply { useController = false; player = exo } },
            modifier = Modifier.fillMaxWidth().height(300.dp).clip(MaterialTheme.shapes.large)
        )

        Text("المقاطع (${st.clips.size})", fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(st.clips) { i, c ->
                FilterChip(selected = st.sel == i, onClick = { st.sel = i }, label = { Text("مقطع ${i + 1} • ${(c.endMs - c.startMs) / 1000}ث") })
            }
            item { AssistChip(onClick = { addClip.launch(arrayOf("video/*")) }, label = { Text("+ إضافة مقطع") }) }
        }

        if (clip != null) {
            Text("القص: ${clip.startMs / 1000.0} ث → ${clip.endMs / 1000.0} ث")
            RangeSlider(
                value = clip.startMs.toFloat()..clip.endMs.toFloat(),
                onValueChange = { r ->
                    if (r.endInclusive - r.start >= 500f) st.clips[st.sel] = clip.copy(startMs = r.start.toLong(), endMs = r.endInclusive.toLong())
                },
                valueRange = 0f..clip.durationMs.toFloat()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GhostButton("تقسيم هنا", {
                    val pos = clip.startMs + exo.currentPosition
                    if (pos > clip.startMs + 300 && pos < clip.endMs - 300) {
                        st.clips[st.sel] = clip.copy(endMs = pos)
                        st.clips.add(st.sel + 1, clip.copy(startMs = pos))
                    } else toast(ctx, "حرّك المؤشر جوه المقطع الأول")
                }, Modifier.weight(1f))
                GhostButton("حذف المقطع", {
                    if (st.clips.size > 1) { st.clips.removeAt(st.sel); st.sel = 0 } else toast(ctx, "لازم يفضل مقطع واحد على الأقل")
                }, Modifier.weight(1f))
            }
            Text("السرعة")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 1f, 1.5f, 2f).forEach { sp ->
                    FilterChip(selected = clip.speed == sp, onClick = { st.clips[st.sel] = clip.copy(speed = sp) }, label = { Text("${sp}x") })
                }
            }
        }

        Text("نص متحرك (كل سطر جملة بتظهر بعد اللي قبلها)", fontWeight = FontWeight.Bold)
        OutlinedTextField(st.lines, { st.lines = it.take(300) }, Modifier.fillMaxWidth(), minLines = 2)
        Text("مدة كل جملة: ${"%.1f".format(st.lineSec)} ث")
        Slider(st.lineSec, { st.lineSec = it }, valueRange = 1f..5f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            POS_NAMES.forEachIndexed { i, t -> FilterChip(selected = st.posIdx == i, onClick = { st.posIdx = i }, label = { Text(t) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TEXT_COLORS.forEachIndexed { i, c ->
                Box(Modifier.size(34.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(c)).clickable { st.colorIdx = i })
            }
        }

        Text("ملصق", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = st.sticker.isEmpty(), onClick = { st.sticker = "" }, label = { Text("بدون") })
            STICKERS.forEach { e -> FilterChip(selected = st.sticker == e, onClick = { st.sticker = e }, label = { Text(e) }) }
        }
        if (st.sticker.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            STICKER_POS.forEachIndexed { i, t -> FilterChip(selected = st.stickerPos == i, onClick = { st.stickerPos = i }, label = { Text(t) }) }
        }

        Text("فلتر", fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(FILTER_NAMES) { i, t -> FilterChip(selected = st.filterIdx == i, onClick = { st.filterIdx = i }, label = { Text(t) }) }
        }

        Text("الموسيقى (ملف صوت من عندك ومرخّص ليك)", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GhostButton(if (st.music == null) "اختار ملف صوت" else "تغيير الصوت", { pickMusic.launch(arrayOf("audio/*")) }, Modifier.weight(1f))
            if (st.music != null) GhostButton("إزالة", { st.music = null }, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(st.mute, { st.mute = it }); Spacer(Modifier.width(8.dp)); Text("كتم صوت الفيديو الأصلي")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("حفظ كمسودة", { Drafts.save(ctx, st.toDraft()); toast(ctx, "اتحفظت المسودة") }, Modifier.weight(1f))
            GradientButton("تصدير ومتابعة", {
                if (st.clips.isEmpty()) { toast(ctx, "ضيف مقطع الأول"); return@GradientButton }
                stage = 1
                val f = File(ctx.cacheDir, "vyro_${System.currentTimeMillis()}.mp4")
                try {
                    startExport(ctx, st, f, { outFile = f; stage = 2 }, { m -> toast(ctx, "فشل التصدير: $m"); stage = 0 })
                } catch (e: Exception) { toast(ctx, "فشل التصدير: ${e.message}"); stage = 0 }
            }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PublishStage(st: StudioState, file: File, back: () -> Unit, done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dur = remember(file) { mediaDuration(ctx, Uri.fromFile(file)) }
    var pos by remember { mutableFloatStateOf(0f) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(pos) { bmp = withContext(Dispatchers.IO) { frameAt(file, (pos * dur * 1000f).toLong()) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("النشر", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text("اختار صورة الغلاف")
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop) }
        Slider(pos, { pos = it })
        OutlinedTextField(st.caption, { st.caption = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("الوصف والهاشتاجات (#مثال)") }, minLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("public" to "عام", "friends" to "أصدقاء", "private" to "خاص").forEach { (k, t) ->
                FilterChip(selected = st.privacy == k, onClick = { st.privacy = k }, label = { Text(t) })
            }
        }
        GradientButton("نشر", {
            busy = true
            scope.launch {
                var coverUri: String? = null
                bmp?.let { b ->
                    val cf = File(ctx.cacheDir, "cover_${System.currentTimeMillis()}.jpg")
                    withContext(Dispatchers.IO) { cf.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
                    coverUri = Uri.fromFile(cf).toString()
                }
                Outbox.add(PendingPost(UUID.randomUUID().toString(), "video", Uri.fromFile(file).toString(), coverUri, "video/mp4", "mp4", st.caption, st.privacy))
                val n = Outbox.flush(ctx.contentResolver)
                toast(ctx, if (n > 0) "اتنشر" else "اتحفظ وهيترفع لما الاتصال يرجع")
                Drafts.delete(ctx, st.draftId)
                busy = false
                done()
            }
        }, Modifier.fillMaxWidth(), loading = busy)
    }
}
