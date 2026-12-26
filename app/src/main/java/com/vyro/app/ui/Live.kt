package com.vyro.app.ui

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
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
        Avatar(r.avatar_url, r.display_name.ifBlank { r.username }, 96.dp, Modifier.align(Alignment.Center))
        Row(Modifier.align(Alignment.TopStart).padding(12.dp), verticalAlignment = Alignment.CenterVertically) { LiveBadge() }
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x66000000)).padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { Icon(Icons.Filled.Visibility, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("${r.viewers}", color = Color.White, fontSize = 12.sp) }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).padding(14.dp)
        ) {
            Text(r.title.ifBlank { "بث مباشر" }, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("@${r.username}", color = Color(0xCCFFFFFF), fontSize = 12.sp)
        }
    }
}

@Composable
fun LiveListScreen(open: (Dest) -> Unit) {
    var rooms by remember { mutableStateOf<List<LiveRoom>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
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
        Spacer(Modifier.height(8.dp))
        val list = rooms?.filter { q.isBlank() || it.title.contains(q, true) || it.username.contains(q, true) || it.display_name.contains(q, true) }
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
    var mic by remember { mutableStateOf(true) }
    var front by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> granted = r.values.all { it } }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }

    if (!AppState.liveOn) { StateScreen(Icons.Filled.VideocamOff, "البث المباشر غير متاح حاليًا"); return }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) CameraPreview(front, Modifier.fillMaxSize())
        else StateScreen(Icons.Filled.VideocamOff, "محتاج صلاحية الكاميرا والمايك", "فعّلها من إعدادات الهاتف", "اطلب الصلاحية", { launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) })

        IconButton(onClick = back, Modifier.align(Alignment.TopStart).padding(8.dp)) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.White) }
        Column(Modifier.align(Alignment.CenterEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IconButton(onClick = { front = !front }, Modifier.clip(CircleShape).background(Color(0x66000000))) { Icon(Icons.Filled.FlipCameraAndroid, "قلب الكاميرا", tint = Color.White) }
            IconButton(onClick = { mic = !mic }, Modifier.clip(CircleShape).background(Color(0x66000000))) { Icon(if (mic) Icons.Filled.Mic else Icons.Filled.MicOff, "المايك", tint = Color.White) }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000)))).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("عنوان البث") }, shape = RoundedCornerShape(16.dp))
            Text("المايك: ${if (mic) "شغّال" else "مقفول"} • الكاميرا: ${if (front) "أمامية" else "خلفية"}", color = Color(0xCCFFFFFF), fontSize = 12.sp)
            GradientButton("بدء البث", {
                busy = true
                scope.launch {
                    try {
                        val id = Api.json.parseToJsonElement(Api.rpc("start_live", buildJsonObject { put("p_title", title) })).jsonPrimitive.content
                        val me = AppState.me!!
                        onStart(LiveRoom(id, me.id, title, "live", me.username, me.display_name, me.avatar_url, 0), mic, front)
                    } catch (e: Exception) { toast(ctx, apiMessage(e)); busy = false }
                }
            }, Modifier.fillMaxWidth(), enabled = granted, loading = busy)
        }
    }
}

private class LiveEvent(val id: String, val time: String, val name: String, val text: String, val gift: String?, val userId: String, val commentId: String?)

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
    val seenGifts = remember { mutableSetOf<String>() }
    var firstLoad by remember { mutableStateOf(true) }
    val state = rememberLazyListState()
    val sel = "profiles!user_id(username,display_name,avatar_url,verified)"

    LaunchedEffect(room.id) {
        if (!host) try { following = Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.${Api.userId}&followee_id=eq.${room.host_id}").isNotEmpty() } catch (e: Exception) { }
    }
    LaunchedEffect(room.id) {
        while (true) {
            try { Api.rpc("live_heartbeat", buildJsonObject { put("p_id", room.id) }) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            delay(15000)
        }
    }
    LaunchedEffect(room.id) {
        while (true) {
            try {
                val comments = Api.list<LiveComment>("live_comments?select=*,$sel&live_id=eq.${room.id}&order=created_at.desc&limit=60")
                val gifts = Api.list<GiftSend>("gift_sends?select=id,sender_id,receiver_id,price,created_at,gifts(name,emoji),sender:profiles!sender_id(username,display_name,avatar_url,verified)&live_id=eq.${room.id}&order=created_at.desc&limit=30")
                val info = Api.list<LiveRoom>("live_rooms?select=*&id=eq.${room.id}&limit=1").firstOrNull()
                if (info != null) { viewers = info.viewers; if (info.status != "live") ended = true }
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
                scope.launch { try { Api.rpc("end_live", buildJsonObject { put("p_id", room.id) }); close() } catch (e: Exception) { toast(ctx, apiMessage(e)) } }
            }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE11D48))) { Text("إنهاء") }
            else IconButton(onClick = close) { Icon(Icons.Filled.Close, "خروج", tint = Color.White) }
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
        burst?.let { Box(Modifier.align(Alignment.Center)) { GiftBurst(it) { burst = null } } }
    }

    if (ended) AlertDialog(
        onDismissRequest = close, title = { Text("انتهى البث") },
        confirmButton = { TextButton(onClick = close) { Text("تمام") } }
    )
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
