package com.vyro.app.ui

import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vyro.app.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private suspend fun loadConvos(): List<Pair<Profile, Message>> {
    val me = Api.userId!!
    val msgs = Api.list<Message>("messages?select=*&or=(sender_id.eq.$me,receiver_id.eq.$me)&order=created_at.desc&limit=300")
    val last = LinkedHashMap<String, Message>()
    for (m in msgs) { val peer = if (m.sender_id == me) m.receiver_id else m.sender_id; if (peer !in last) last[peer] = m }
    if (last.isEmpty()) return emptyList()
    val profiles = Api.list<Profile>("profiles?select=*&id=in.(${last.keys.joinToString(",")})").associateBy { it.id }
    return last.mapNotNull { (id, m) -> profiles[id]?.let { it to m } }
}

@Composable
fun InboxScreen(open: (Dest) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("الرسائل", style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { open(Dest.Notifications) }) { Icon(Icons.Filled.Notifications, "الإشعارات") }
        }
        var q by remember { mutableStateOf("") }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            placeholder = { Text("ابحث في المحادثات") }, leadingIcon = { Icon(Icons.Filled.Search, null) })
        Load(key = "convos", block = { loadConvos() }) { all, reload ->
            val list = all.filter { q.isBlank() || it.first.username.contains(q, true) || it.first.display_name.contains(q, true) }
            if (all.isEmpty()) EmptyState("مفيش رسائل. ادخل بروفايل حد وابعتله رسالة.", Icons.Filled.MailOutline)
            else if (list.isEmpty()) EmptyState("مفيش نتائج للبحث", Icons.Filled.SearchOff)
            else LazyColumn {
                items(list, key = { it.first.id }) { (p, m) ->
                    Row(Modifier.fillMaxWidth().clickable { open(Dest.Chat(p.id, p.display_name.ifBlank { p.username })) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.avatar_url, p.display_name.ifBlank { p.username }, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            NameWithBadge(ProfileLite(p.username, p.display_name, p.avatar_url, p.verified))
                            Text(if (m.body.isBlank()) "📷 صورة" else m.body, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(m.created_at.take(10), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun NotificationsScreen(back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("الإشعارات", style = MaterialTheme.typography.titleLarge)
        }
        Load(key = "notifs", block = {
            val l = Api.list<Notif>("notifications?select=*,actor:profiles!actor_id(username,display_name,avatar_url,verified)&order=created_at.desc&limit=60")
            try { Api.patch("notifications?user_id=eq.${Api.userId}&read=eq.false", buildJsonObject { put("read", true) }) } catch (_: Exception) {}
            l
        }) { list, _ ->
            if (list.isEmpty()) EmptyState("مفيش إشعارات", Icons.Filled.NotificationsNone)
            else LazyColumn {
                items(list, key = { it.id }) { n ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(n.actor?.avatar_url, n.actor.name(), 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(if (n.type == "system") "VYRO" else n.actor.name(), style = MaterialTheme.typography.titleSmall)
                            Text(n.body)
                            Text(n.created_at.shortDate(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatScreen(peerId: String, peerName: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Api.userId!!
    var msgs by remember { mutableStateOf<List<Message>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    val path = "messages?select=*&or=(and(sender_id.eq.$me,receiver_id.eq.$peerId),and(sender_id.eq.$peerId,receiver_id.eq.$me))&order=created_at.asc&limit=200"

    suspend fun refresh() { msgs = Api.list(path) }

    LaunchedEffect(Unit) {
        while (true) {
            try { refresh() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            delay(3000)
        }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) state.animateScrollToItem(msgs.size - 1) }

    suspend fun send(body: String, image: String?) {
        Api.insert("messages", buildJsonObject {
            put("sender_id", me); put("receiver_id", peerId); put("body", body)
            if (image != null) put("image_url", image)
        })
        refresh()
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) scope.launch {
            try {
                val cr = ctx.contentResolver
                val mime = cr.getType(u) ?: "image/jpeg"
                val url = Api.upload(cr, u, mime, MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg")
                send("", url)
            } catch (e: Exception) { toast(ctx, apiMessage(e)) }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text(peerName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("إبلاغ") }, onClick = { menu = false; report = true })
                    DropdownMenuItem(text = { Text("حظر") }, onClick = {
                        menu = false
                        scope.launch {
                            try { Api.insert("blocks", buildJsonObject { put("blocker_id", me); put("blocked_id", peerId) }); toast(ctx, "تم الحظر"); back() }
                            catch (e: Exception) { toast(ctx, apiMessage(e)) }
                        }
                    })
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(msgs, key = { it.id }) { m ->
                val mineMsg = m.sender_id == me
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mineMsg) Arrangement.Start else Arrangement.End) {
                    Column(
                        Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (mineMsg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)
                    ) {
                        if (m.image_url != null) AsyncImage(m.image_url, null, Modifier.size(200.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                        if (m.body.isNotBlank()) Text(m.body, color = if (mineMsg) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        if (mineMsg) Icon(Icons.Filled.Check, "اتبعتت", tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f), modifier = Modifier.size(14.dp).align(Alignment.End))
                    }
                }
            }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { pickImage.launch("image/*") }) { Icon(Icons.Filled.Image, "صورة") }
            OutlinedTextField(text, { text = it.take(2000) }, Modifier.weight(1f), placeholder = { Text("اكتب رسالة...") }, maxLines = 4)
            IconButton(onClick = {
                val t = text.trim()
                if (t.isNotEmpty()) scope.launch {
                    try { send(t, null); text = "" } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                }
            }) { Icon(Icons.AutoMirrored.Filled.Send, "إرسال", tint = MaterialTheme.colorScheme.primary) }
        }
    }
    if (report) ReportDialog("user", peerId) { report = false }
}
