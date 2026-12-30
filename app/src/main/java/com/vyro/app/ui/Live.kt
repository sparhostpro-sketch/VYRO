package com.vyro.app.ui

import android.Manifest
import android.os.Build
import android.webkit.MimeTypeMap
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.vyro.app.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

val LIVE_CATEGORIES = listOf("general" to "عام", "music" to "موسيقى", "talk" to "حوارات", "gaming" to "ألعاب", "education" to "تعليم", "sports" to "رياضة", "art" to "فن")
fun catName(k: String) = LIVE_CATEGORIES.firstOrNull { it.first == k }?.second ?: "عام"

@Composable
private fun LiveBadge() {
    Text("LIVE", color = Color.White, fontWeight = FontWeight.Black, fontSize = 11.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFE11D48)).padding(horizontal = 7.dp, vertical = 2.dp))
}

@Composable
private fun LiveCard(r: LiveRoom, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3B1E7A), Color(0xFF1B2A6B)))).clickable(onClick = onClick)
    ) {
        if (!r.cover_url.isNullOrBlank()) AsyncImage(r.cover_url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Avatar(r.avatar_url, r.display_name.ifBlank { r.username }, 96.dp, Modifier.align(Alignment.Center))
        Row(Modifier.align(Alignment.TopStart).padding(12.dp), verticalAlignment = Alignment.CenterVertically) { LiveBadge() }
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x66000000)).padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { Icon(Icons.Filled.Visibility, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("${r.viewers}", color = Color.White, fontSize = 12.sp) }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).padding(14.dp)
        ) {
            Text(r.title.ifBlank { "بث مباشر" }, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("@${r.username} • ${catName(r.category)}", color = Color(0xCCFFFFFF), fontSize = 12.sp)
        }
    }
}

@Composable
fun LiveListScreen(open: (Dest) -> Unit) {
    var rooms by remember { mutableStateOf<List<LiveRoom>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            try { rooms = Api.list("live_rooms?select=*&status=eq.live&order=started_at.desc&limit=50"); failed = false }
            catch (e: CancellationException) { throw e } catch (e: Exception) { if (rooms == null) failed = true }
            delay(6000)
        }
    }
    if (!AppState.liveOn) { StateScreen(Icons.Filled.VideocamOff, "البث المباشر غير متاح حاليًا", "الإدارة أوقفته مؤقتًا"); return }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("ابحث عن بث") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(16.dp)
            )
            GradientButton("ابدأ بث", { open(Dest.LiveSetup) }, Modifier.width(100.dp))
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            item { FilterChip(selected = cat.isEmpty(), onClick = { cat = "" }, label = { Text("الكل") }) }
            items(LIVE_CATEGORIES.size) { i -> val c = LIVE_CATEGORIES[i]; FilterChip(selected = cat == c.first, onClick = { cat = c.first }, label = { Text(c.second) }) }
        }
        val list = rooms?.filter { (cat.isEmpty() || it.category == cat) && (q.isBlank() || it.title.contains(q, true) || it.username.contains(q, true) || it.display_name.contains(q, true)) }
        when {
            list == null && failed -> ErrorBox("مش قادر أحمّل البثوث") { failed = false }
            list == null -> Spinner()
            list.isEmpty() -> StateScreen(Icons.Filled.Sensors, if (q.isBlank()) "مفيش بث دلوقتي" else "مفيش نتائج", "كن أول واحد يبث", "ابدأ بث", { open(Dest.LiveSetup) })
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(list, key = { it.id }) { r -> LiveCard(r) { open(Dest.Live(r, r.host_id == Api.userId)) } }
            }
        }
    }
}

private fun Context.lifecycleOwner(): LifecycleOwner? {
    var c: Context = this
    while (c is ContextWrapper) { if (c is LifecycleOwner) return c; c = c.baseContext }
    return null
}

@Composable
private fun CameraPreview(front: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val owner = remember { ctx.lifecycleOwner() }
    val providerFuture = remember { ProcessCameraProvider.getInstance(ctx) }
    var pv by remember { mutableStateOf<PreviewView?>(null) }
    AndroidView(factory = { c -> PreviewView(c).also { pv = it } }, modifier = modifier)
    LaunchedEffect(pv, front) {
        val view = pv ?: return@LaunchedEffect
        val o = owner ?: return@LaunchedEffect
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                provider.unbindAll()
                provider.bindToLifecycle(o, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview)
            } catch (e: Exception) { }
        }, ContextCompat.getMainExecutor(ctx))
    }
    DisposableEffect(Unit) { onDispose { try { providerFuture.get().unbindAll() } catch (e: Exception) { } } }
}

@Composable
fun LiveSetupScreen(back: () -> Unit, onStart: (LiveRoom, Boolean, Boolean) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("general") }
    var coverUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var mic by remember { mutableStateOf(true) }
    var front by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    fun hasPerms() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasPerms()) }
    val perms = remember {
        buildList {
            add(Manifest.permission.CAMERA); add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasPerms() }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { persistRead(ctx, u); coverUri = u } }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(perms) }

    if (!AppState.liveOn) { StateScreen(Icons.Filled.VideocamOff, "البث المباشر غير متاح حاليًا"); return }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) CameraPreview(front, Modifier.fillMaxSize())
        else StateScreen(Icons.Filled.VideocamOff, "محتاج صلاحية الكاميرا والمايك", "فعّلها من إعدادات الهاتف", "اطلب الصلاحية", { launcher.launch(perms) })

        IconButton(onClick = back, Modifier.align(Alignment.TopStart).padding(8.dp)) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.White) }
        Column(Modifier.align(Alignment.CenterEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IconButton(onClick = { front = !front }, Modifier.clip(CircleShape).background(Color(0x66000000))) { Icon(Icons.Filled.FlipCameraAndroid, "قلب الكاميرا", tint = Color.White) }
            IconButton(onClick = { mic = !mic }, Modifier.clip(CircleShape).background(Color(0x66000000))) { Icon(if (mic) Icons.Filled.Mic else Icons.Filled.MicOff, "المايك", tint = Color.White) }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 430.dp).verticalScroll(rememberScrollState())
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000)))).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("عنوان البث") }, shape = RoundedCornerShape(16.dp))
            OutlinedTextField(desc, { desc = it.take(300) }, Modifier.fillMaxWidth(), minLines = 2, placeholder = { Text("وصف البث (اختياري)") }, shape = RoundedCornerShape(16.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LIVE_CATEGORIES.size) { i -> val c = LIVE_CATEGORIES[i]; FilterChip(selected = cat == c.first, onClick = { cat = c.first }, label = { Text(c.second) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(if (coverUri == null) "صورة غلاف (اختياري)" else "تم اختيار الغلاف", { pickCover.launch(arrayOf("image/*")) }, Modifier.weight(1f).height(44.dp))
                if (coverUri != null) TextButton(onClick = { coverUri = null }) { Text("إزالة") }
            }
            Text("المايك: ${if (mic) "شغّال" else "مقفول"} • الكاميرا: ${if (front) "أمامية" else "خلفية"}", color = Color(0xCCFFFFFF), fontSize = 12.sp)
            GradientButton("بدء البث", {
                busy = true
                scope.launch {
                    try {
                        // تحرير الكاميرا من المعاينة قبل ما LiveKit يفتحها (سبب الشاشة السودا)
                        try { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } catch (e: Exception) { }
                        delay(700)
                        val cr = ctx.contentResolver
                        val coverUrl = coverUri?.let { u ->
                            val mime = cr.getType(u) ?: "image/jpeg"
                            Api.upload(cr, u, mime, MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg")
                        }
                        val id = Api.json.parseToJsonElement(Api.rpc("start_live2", buildJsonObject {
                            put("p_title", title); put("p_desc", desc); put("p_cat", cat); put("p_cover", coverUrl)
                        })).jsonPrimitive.content
                        val me = AppState.me!!
                        onStart(LiveRoom(id, me.id, title, "live", me.username, me.display_name, me.avatar_url, 0, desc, cat, coverUrl), mic, front)
                    } catch (e: Exception) { toast(ctx, apiMessage(e)); busy = false }
                }
            }, Modifier.fillMaxWidth(), enabled = granted, loading = busy)
        }
    }
}

private class LiveEvent(val id: String, val time: String, val name: String, val text: String, val gift: String?, val userId: String, val commentId: String?)
private class Particle(val id: Long, val x: Float, val y: Float, val emoji: String)

@Composable
private fun FloatingEmoji(p: Particle, onEnd: () -> Unit) {
    val prog = remember { Animatable(0f) }
    LaunchedEffect(Unit) { prog.animateTo(1f, tween(1100)); onEnd() }
    Text(
        p.emoji, fontSize = 30.sp,
        modifier = Modifier
            .offset { IntOffset((p.x + sin(prog.value * 6f) * 14f).roundToInt(), (p.y - prog.value * 280f).roundToInt()) }
            .graphicsLayer { alpha = 1f - prog.value; scaleX = 0.8f + prog.value * 0.5f; scaleY = 0.8f + prog.value * 0.5f }
    )
}

private val TAP_EFFECTS = listOf("❤️" to "قلوب", "🔥" to "نار", "⭐" to "نجوم")

@Composable
fun LiveRoomScreen(room: LiveRoom, host: Boolean, mic: Boolean, front: Boolean, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<LiveEvent>>(emptyList()) }
    var viewers by remember { mutableLongStateOf(room.viewers) }
    var ended by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var showGifts by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var delTarget by remember { mutableStateOf<LiveEvent?>(null) }
    var burst by remember { mutableStateOf<String?>(null) }
    var following by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf<LiveStats?>(null) }
    var taps by remember { mutableLongStateOf(room.taps) }
    var pendingTaps by remember { mutableIntStateOf(0) }
    var inflightN by remember { mutableIntStateOf(0) }
    var seq by remember { mutableLongStateOf(System.currentTimeMillis() * 1000) }
    var effect by remember { mutableIntStateOf(0) }
    val particles = remember { mutableStateListOf<Particle>() }
    var particleId by remember { mutableLongStateOf(0) }
    val seenGifts = remember { mutableSetOf<String>() }
    var firstLoad by remember { mutableStateOf(true) }
    val state = rememberLazyListState()
    val sel = "profiles!user_id(username,display_name,avatar_url,verified)"

    fun spawn(x: Float, y: Float) {
        if (particles.size > 40) particles.removeAt(0)
        particleId++
        particles.add(Particle(particleId, x, y, TAP_EFFECTS[effect].first))
    }

    LaunchedEffect(room.id) {
        if (!host) try { following = Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.${Api.userId}&followee_id=eq.${room.host_id}").isNotEmpty() } catch (e: Exception) { }
    }
    LaunchedEffect(room.id) {
        while (true) {
            try { Api.rpc("live_heartbeat", buildJsonObject { put("p_id", room.id) }) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            delay(15000)
        }
    }
    // إرسال التكبيسات على دفعات. نفس الدفعة بتتعاد بنفس الرقم لو فشلت، والسيرفر بيتجاهل المكرر
    LaunchedEffect(room.id) {
        while (true) {
            delay(700)
            if (inflightN == 0 && pendingTaps > 0) { inflightN = pendingTaps; pendingTaps = 0; seq++ }
            if (inflightN > 0) {
                try {
                    val total = Api.rpc("live_tap", buildJsonObject { put("p_live", room.id); put("p_seq", seq); put("p_n", inflightN) }).trim().toLong()
                    taps = maxOf(taps, total); inflightN = 0
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { if ("live_ended" in e.message.orEmpty()) inflightN = 0 }
            }
        }
    }
    LaunchedEffect(room.id) {
        while (true) {
            try {
                val comments = Api.list<LiveComment>("live_comments?select=*,$sel&live_id=eq.${room.id}&order=created_at.desc&limit=60")
                val gifts = Api.list<GiftSend>("gift_sends?select=id,sender_id,receiver_id,price,created_at,gifts(name,emoji),sender:profiles!sender_id(username,display_name,avatar_url,verified)&live_id=eq.${room.id}&order=created_at.desc&limit=30")
                val info = Api.list<LiveRoom>("live_rooms?select=*&id=eq.${room.id}&limit=1").firstOrNull()
                if (info != null) {
                    viewers = info.viewers
                    if (info.status != "live") ended = true
                    if (info.taps > taps) {
                        repeat((info.taps - taps).toInt().coerceAtMost(6)) { spawn(Random.nextFloat() * 700f + 100f, 1500f) }
                        taps = info.taps
                    }
                }
                val merged = (comments.map { LiveEvent(it.id, it.created_at, it.profiles.name(), it.body, null, it.user_id, it.id) } +
                    gifts.map { LiveEvent("g" + it.id, it.created_at, it.sender.name(), "أرسل ${it.gifts?.name.orEmpty()}", it.gifts?.emoji ?: "🎁", it.sender_id, null) })
                    .sortedBy { it.time }
                if (!firstLoad) merged.firstOrNull { it.gift != null && it.id !in seenGifts }?.let { if (burst == null) burst = it.gift }
                merged.filter { it.gift != null }.forEach { seenGifts.add(it.id) }
                firstLoad = false
                events = merged
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            delay(2500)
        }
    }
    LaunchedEffect(events.size) { if (events.isNotEmpty()) state.animateScrollToItem(events.size - 1) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LiveVideoView(room.id, host, mic, front, Modifier.fillMaxSize())

        // منطقة التكبيس: كل لمسة = تكبيسة واحدة
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { off ->
                pendingTaps++; taps++
                spawn(off.x, off.y)
            }
        })

        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent))).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(room.avatar_url, room.display_name.ifBlank { room.username }, 40.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(room.display_name.ifBlank { room.username }, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveBadge(); Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Visibility, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(3.dp))
                    Text("$viewers", color = Color.White, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("❤ $taps", color = Color.White, fontSize = 12.sp)
                }
                if (room.title.isNotBlank()) Text(room.title, color = Color(0xCCFFFFFF), fontSize = 11.sp, maxLines = 1)
            }
            if (!host && !following) GradientButton("متابعة", {
                following = true
                scope.launch {
                    try { Api.insert("follows", buildJsonObject { put("follower_id", Api.userId); put("followee_id", room.host_id) }) }
                    catch (e: Exception) { following = false; toast(ctx, apiMessage(e)) }
                }
            }, Modifier.width(80.dp).height(36.dp))
            if (!host) IconButton(onClick = { report = true }) { Icon(Icons.Filled.Flag, "إبلاغ", tint = Color.White) }
            if (host) Button(onClick = {
                scope.launch {
                    try {
                        Api.rpc("end_live", buildJsonObject { put("p_id", room.id) })
                        stats = try { Api.json.decodeFromString<LiveStats>(Api.rpc("live_stats", buildJsonObject { put("p_live", room.id) })) } catch (e: Exception) { null }
                        if (stats == null) close()
                    } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE11D48))) { Text("إنهاء") }
            else IconButton(onClick = close) { Icon(Icons.Filled.Close, "خروج", tint = Color.White) }
        }

        // اختيار تأثير التكبيس
        Column(Modifier.align(Alignment.CenterStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TAP_EFFECTS.forEachIndexed { i, e ->
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(if (effect == i) Color(0x88FFFFFF) else Color(0x55000000)).clickable { effect = i },
                    Alignment.Center
                ) { Text(e.first, fontSize = 18.sp) }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
            LazyColumn(
                Modifier.fillMaxWidth(0.8f).heightIn(max = 230.dp).padding(horizontal = 12.dp),
                state = state, verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(events, key = { it.id }) { e ->
                    Row(
                        Modifier.clip(RoundedCornerShape(14.dp))
                            .background(if (e.gift != null) Color(0x887C3AED) else Color(0x66000000))
                            .clickable(enabled = host && e.commentId != null) { delTarget = e }.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(e.name, color = Color(0xFFC4B5FD), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(if (e.gift != null) "${e.text} ${e.gift}" else e.text, color = Color.White, fontSize = 13.sp)
                    }
                }
            }
            if (!ended) Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it.take(300) }, Modifier.weight(1f), placeholder = { Text("اكتب تعليق...", color = Color(0xAAFFFFFF)) },
                    singleLine = true, shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
                IconButton(onClick = {
                    val t = text.trim()
                    if (t.isNotEmpty()) scope.launch {
                        try {
                            Api.insert("live_comments", buildJsonObject { put("live_id", room.id); put("user_id", Api.userId); put("body", t) })
                            text = ""
                        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, "إرسال", tint = Color.White) }
                if (!host && AppState.giftsOn) IconButton(onClick = { showGifts = true }, Modifier.clip(CircleShape).background(BrandBrush)) {
                    Icon(Icons.Filled.CardGiftcard, "هدية", tint = Color.White)
                }
            }
        }
        particles.toList().forEach { p -> key(p.id) { FloatingEmoji(p) { particles.remove(p) } } }
        burst?.let { Box(Modifier.align(Alignment.Center)) { GiftBurst(it) { burst = null } } }
    }

    if (ended && !host) AlertDialog(
        onDismissRequest = close, title = { Text("انتهى البث") },
        confirmButton = { TextButton(onClick = close) { Text("تمام") } }
    )
    stats?.let { st ->
        AlertDialog(
            onDismissRequest = close,
            title = { Text("إحصائيات البث") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("المدة: ${st.duration_s / 60}:${"%02d".format(st.duration_s % 60)}")
                    Text("أعلى عدد مشاهدين: ${st.peak_viewers}")
                    Text("إجمالي المشاهدين: ${st.viewers_total}")
                    Text("التكبيسات: ${st.taps}")
                    Text("الهدايا: ${st.gifts_count} (قيمتها ${st.gifts_value} عملة)")
                    Text("التعليقات: ${st.comments}")
                }
            },
            confirmButton = { TextButton(onClick = close) { Text("تمام") } }
        )
    }
    if (showGifts) GiftSheet(room.host_id, null, room.id, { showGifts = false }) { g -> burst = g.emoji; showGifts = false }
    if (report) ReportDialog("live", room.id) { report = false }
    delTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { delTarget = null },
            title = { Text("حذف التعليق؟") }, text = { Text("${t.name}: ${t.text}") },
            confirmButton = {
                TextButton(onClick = {
                    delTarget = null
                    scope.launch { try { Api.remove("live_comments?id=eq.${t.commentId}") } catch (e: Exception) { toast(ctx, apiMessage(e)) } }
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { delTarget = null }) { Text("إلغاء") } }
        )
    }
}
