package com.vyro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vyro.app.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Composable
fun LiveListScreen(open: (Dest) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var rooms by remember { mutableStateOf<List<LiveRoom>?>(null) }
    var dialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            try { rooms = Api.list("live_rooms?select=*&status=eq.live&order=started_at.desc&limit=50") }
            catch (e: CancellationException) { throw e } catch (_: Exception) {}
            delay(6000)
        }
    }

    Box(Modifier.fillMaxSize().padding(top = 52.dp)) {
        val list = rooms
        when {
            list == null -> Spinner()
            list.isEmpty() -> EmptyState("مفيش بث دلوقتي")
            else -> LazyColumn(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { r ->
                    Card(Modifier.fillMaxWidth().clickable { open(Dest.Live(r, r.host_id == Api.userId)) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(r.avatar_url, r.display_name.ifBlank { r.username }, 48.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.display_name.ifBlank { r.username }, fontWeight = FontWeight.Bold)
                                Text(r.title.ifBlank { "بث مباشر" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("🔴 ${r.viewers}")
                        }
                    }
                }
            }
        }
        if (AppState.liveOn) ExtendedFloatingActionButton(
            onClick = { dialog = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            icon = { Icon(Icons.Filled.Videocam, null) }, text = { Text("ابدأ بث") }
        )
    }
    if (dialog) AlertDialog(
        onDismissRequest = { dialog = false },
        title = { Text("عنوان البث") },
        text = { OutlinedTextField(title, { title = it.take(80) }, singleLine = true, placeholder = { Text("عنوان اختياري") }) },
        confirmButton = {
            TextButton(onClick = {
                dialog = false
                scope.launch {
                    try {
                        val id = Api.json.parseToJsonElement(Api.rpc("start_live", buildJsonObject { put("p_title", title) })).jsonPrimitive.content
                        val me = AppState.me!!
                        open(Dest.Live(LiveRoom(id, me.id, title, "live", me.username, me.display_name, me.avatar_url, 0), true))
                        title = ""
                    } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                }
            }) { Text("ابدأ") }
        },
        dismissButton = { TextButton(onClick = { dialog = false }) { Text("إلغاء") } }
    )
}

private class LiveEvent(val id: String, val time: String, val name: String, val text: String, val gift: String?, val userId: String, val commentId: String?)

@Composable
fun LiveRoomScreen(room: LiveRoom, host: Boolean, close: () -> Unit) {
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
    val seenGifts = remember { mutableSetOf<String>() }
    var firstLoad by remember { mutableStateOf(true) }
    val state = rememberLazyListState()
    val sel = "profiles(username,display_name,avatar_url,verified)"

    LaunchedEffect(room.id) {
        while (true) {
            try { Api.rpc("live_heartbeat", buildJsonObject { put("p_id", room.id) }) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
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
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            delay(2500)
        }
    }
    LaunchedEffect(events.size) { if (events.isNotEmpty()) state.animateScrollToItem(events.size - 1) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(room.avatar_url, room.display_name.ifBlank { room.username }, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(room.display_name.ifBlank { room.username }, fontWeight = FontWeight.Bold)
                    Text("🔴 $viewers مشاهد  ${room.title}", style = MaterialTheme.typography.bodySmall)
                }
                if (!host) IconButton(onClick = { report = true }) { Icon(Icons.Filled.Flag, "إبلاغ") }
                if (host) Button(onClick = {
                    scope.launch {
                        try { Api.rpc("end_live", buildJsonObject { put("p_id", room.id) }); close() } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("إنهاء") }
                else IconButton(onClick = close) { Icon(Icons.Filled.Close, "خروج") }
            }
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Text("غرفة البث: التعليقات والهدايا والمشاهدين شغالة. نقل الصوت والصورة هيتفعّل في المرحلة 2 (LiveKit).", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(events, key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (e.gift != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = host && e.commentId != null) { delTarget = e }.padding(10.dp)
                    ) {
                        Text(e.name, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(if (e.gift != null) "${e.text} ${e.gift}" else e.text)
                    }
                }
            }
            if (!ended) Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!host && AppState.giftsOn) IconButton(onClick = { showGifts = true }) { Icon(Icons.Filled.CardGiftcard, "هدية", tint = MaterialTheme.colorScheme.primary) }
                OutlinedTextField(text, { text = it.take(300) }, Modifier.weight(1f), placeholder = { Text("اكتب تعليق...") }, singleLine = true)
                IconButton(onClick = {
                    val t = text.trim()
                    if (t.isNotEmpty()) scope.launch {
                        try {
                            Api.insert("live_comments", buildJsonObject { put("live_id", room.id); put("user_id", Api.userId); put("body", t) })
                            text = ""
                        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, "إرسال", tint = MaterialTheme.colorScheme.primary) }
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
