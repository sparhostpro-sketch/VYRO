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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vyro.app.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import java.util.UUID

private class ConvoRow(val profile: Profile, val last: Message, val unread: Long, val online: Boolean, val isRequest: Boolean)

private suspend fun loadConvos(): List<ConvoRow> {
    val me = Api.userId!!
    val msgs = Api.list<Message>("messages?select=*&or=(sender_id.eq.$me,receiver_id.eq.$me)&order=created_at.desc&limit=400")
    val last = LinkedHashMap<String, Message>()
    val iSent = HashSet<String>()
    for (m in msgs) {
        val peer = if (m.sender_id == me) m.receiver_id else m.sender_id
        if (peer !in last) last[peer] = m
        if (m.sender_id == me) iSent.add(peer)
    }
    if (last.isEmpty()) return emptyList()
    val ids = last.keys.toList()
    val idList = ids.joinToString(",")
    val profiles = Api.list<Profile>("profiles?select=*&id=in.($idList)").associateBy { it.id }
    val following = try { Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.$me&followee_id=in.($idList)").map { it.followee_id }.toSet() } catch (e: Exception) { emptySet() }
    val unread = try { Api.json.decodeFromString<List<UnreadRow>>(Api.rpc("unread_counts")).associate { it.peer_id to it.cnt } } catch (e: Exception) { emptyMap() }
    val online = try {
        Api.json.decodeFromString<List<OnlineRow>>(Api.rpc("online_map", buildJsonObject { put("p_ids", buildJsonArray { ids.forEach { add(it) } }) })).associate { it.user_id to it.online }
    } catch (e: Exception) { emptyMap() }
    return last.mapNotNull { (id, m) ->
        val p = profiles[id] ?: return@mapNotNull null
        ConvoRow(p, m, unread[id] ?: 0, online[id] ?: false, id !in following && id !in iSent)
    }
}

@Composable
fun InboxScreen(open: (Dest) -> Unit) {
    var rows by remember { mutableStateOf<List<ConvoRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        while (true) {
            try { rows = loadConvos(); error = null }
            catch (e: CancellationException) { throw e } catch (e: Exception) { if (rows == null) error = apiMessage(e) }
            delay(10000)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("الرسائل", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(onClick = { open(Dest.Notifications) }) {
                BadgedBox(badge = { if (AppState.unreadNotifs > 0) Badge { Text(AppState.unreadNotifs.toString()) } }) { Icon(Icons.Filled.Notifications, "الإشعارات") }
            }
        }
        OutlinedTextField(
            q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, shape = RoundedCornerShape(16.dp),
            placeholder = { Text("ابحث في المحادثات") }, leadingIcon = { Icon(Icons.Filled.Search, null) }
        )
        val all = rows
        val requestsCount = all?.count { it.isRequest } ?: 0
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("المحادثات") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("الطلبات${if (requestsCount > 0) " ($requestsCount)" else ""}") })
        }
        when {
            all == null && error != null -> ErrorBox(error!!) { error = null; tick++ }
            all == null -> Spinner()
            else -> {
                val list = all.filter { (if (tab == 0) !it.isRequest else it.isRequest) && (q.isBlank() || it.profile.username.contains(q, true) || it.profile.display_name.contains(q, true)) }
                if (list.isEmpty()) {
                    if (all.isEmpty()) EmptyState("مفيش رسائل. ادخل بروفايل حد وابعتله رسالة.", Icons.Filled.MailOutline)
                    else if (q.isNotBlank()) EmptyState("مفيش نتائج للبحث", Icons.Filled.SearchOff)
                    else EmptyState(if (tab == 0) "مفيش محادثات" else "مفيش طلبات مراسلة", Icons.Filled.MailOutline)
                } else LazyColumn {
                    items(list, key = { it.profile.id }) { r ->
                        val p = r.profile
                        Row(
                            Modifier.fillMaxWidth().clickable { open(Dest.Chat(p.id, p.display_name.ifBlank { p.username })) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarWithStatus(p.avatar_url, p.display_name.ifBlank { p.username }, 52.dp, r.online)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                NameWithBadge(ProfileLite(p.username, p.display_name, p.avatar_url, p.verified))
                                val mineLast = r.last.sender_id == Api.userId
                                Text(
                                    (if (mineLast) "أنت: " else "") + (if (r.last.body.isBlank()) "📷 صورة" else r.last.body),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (r.unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (r.unread > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(formatTime(r.last.created_at), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                if (r.unread > 0) Box(
                                    Modifier.padding(top = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(horizontal = 7.dp, vertical = 2.dp)
                                ) { Text(if (r.unread > 99) "99+" else r.unread.toString(), color = Color.White, fontSize = 11.sp) }
                            }
                        }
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
            try { Api.patch("notifications?user_id=eq.${Api.userId}&read=eq.false", buildJsonObject { put("read", true) }); AppState.unreadNotifs = 0 } catch (_: Exception) {}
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

private class Bubble(val id: String, val msg: Message?, val pendingText: String?, val failed: Boolean = false)

@Composable
fun ChatScreen(peerId: String, peerName: String, back: () -> Unit, openProfile: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Api.userId!!
    var msgs by remember { mutableStateOf<List<Message>>(emptyList()) }
    val pending = remember { mutableStateListOf<Bubble>() }
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var peer by remember { mutableStateOf<Profile?>(null) }
    var online by remember { mutableStateOf(false) }
    var lastSeen by remember { mutableStateOf<String?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    val path = "messages?select=*&or=(and(sender_id.eq.$me,receiver_id.eq.$peerId),and(sender_id.eq.$peerId,receiver_id.eq.$me))&order=created_at.asc&limit=300"

    suspend fun refresh() {
        msgs = Api.list(path)
        loadFailed = false
        if (msgs.any { it.sender_id == peerId && it.read_at == null }) {
            try { Api.rpc("mark_read", buildJsonObject { put("p_peer", peerId) }) } catch (e: Exception) { }
        }
    }

    LaunchedEffect(peerId) {
        try { peer = Api.list<Profile>("profiles?select=*&id=eq.$peerId&limit=1").firstOrNull() } catch (e: Exception) { }
        while (true) {
            try { refresh() } catch (e: CancellationException) { throw e } catch (_: Exception) { if (msgs.isEmpty()) loadFailed = true }
            try {
                val ex = Api.json.decodeFromString<Extras>(Api.rpc("get_profile_extras", buildJsonObject { put("p_user", peerId) }))
                online = ex.online; lastSeen = ex.last_seen
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            delay(3000)
        }
    }
    LaunchedEffect(msgs.size, pending.size) { val n = msgs.size + pending.size; if (n > 0) state.animateScrollToItem(n - 1) }

    suspend fun doSend(body: String, image: String?) {
        Api.insert("messages", buildJsonObject {
            put("sender_id", me); put("receiver_id", peerId); put("body", body)
            if (image != null) put("image_url", image)
        })
    }

    fun send(body: String) {
        val b = Bubble(UUID.randomUUID().toString(), null, body)
        pending.add(b)
        scope.launch {
            try { doSend(body, null); refresh(); pending.removeAll { it.id == b.id } }
            catch (e: Exception) {
                val i = pending.indexOfFirst { it.id == b.id }
                if (i >= 0) pending[i] = Bubble(b.id, null, body, failed = true)
                toast(ctx, apiMessage(e))
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) scope.launch {
            try {
                val cr = ctx.contentResolver
                val mime = cr.getType(u) ?: "image/jpeg"
                val url = Api.upload(cr, u, mime, MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg")
                doSend("", url); refresh()
            } catch (e: Exception) { toast(ctx, apiMessage(e)) }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Row(Modifier.weight(1f).clickable { openProfile(peerId) }, verticalAlignment = Alignment.CenterVertically) {
                AvatarWithStatus(peer?.avatar_url, peerName, 40.dp, online)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(peerName, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        if (online) "متصل الآن" else lastSeen?.let { "آخر ظهور ${formatTime(it)}" } ?: "@${peer?.username.orEmpty()}",
                        fontSize = 11.sp, color = if (online) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("عرض الملف الشخصي") }, onClick = { menu = false; openProfile(peerId) })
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
        if (loadFailed) ErrorBox("مش قادر أحمّل الرسائل") { loadFailed = false }
        else LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(msgs, key = { it.id }) { m ->
                val mine = m.sender_id == me
                MessageBubble(mine, m.body, m.image_url, formatTime(m.created_at)) {
                    if (mine) Icon(
                        if (m.read_at != null) Icons.Filled.DoneAll else Icons.Filled.Done, if (m.read_at != null) "اتقرأت" else "اتبعتت",
                        tint = if (m.read_at != null) Color(0xFF67E8F9) else Color(0xB3FFFFFF), modifier = Modifier.size(14.dp)
                    )
                }
            }
            items(pending.toList(), key = { it.id }) { b ->
                MessageBubble(true, b.pendingText.orEmpty(), null, if (b.failed) "فشل الإرسال" else "جاري الإرسال") {
                    Icon(if (b.failed) Icons.Filled.ErrorOutline else Icons.Filled.Schedule, null, tint = Color(0xB3FFFFFF), modifier = Modifier.size(14.dp))
                }
            }
        }
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { pickImage.launch("image/*") }) { Icon(Icons.Filled.Image, "صورة") }
            OutlinedTextField(text, { text = it.take(2000) }, Modifier.weight(1f), placeholder = { Text("اكتب رسالة...") }, maxLines = 4, shape = RoundedCornerShape(24.dp))
            IconButton(
                onClick = { val t = text.trim(); if (t.isNotEmpty()) { text = ""; send(t) } },
                modifier = Modifier.clip(CircleShape).background(BrandBrush)
            ) { Icon(Icons.AutoMirrored.Filled.Send, "إرسال", tint = Color.White) }
        }
    }
    if (report) ReportDialog("user", peerId) { report = false }
}

@Composable
private fun MessageBubble(mine: Boolean, body: String, image: String?, time: String, status: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.Start else Arrangement.End) {
        Column(
            Modifier.widthIn(max = 290.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = if (mine) 4.dp else 18.dp, bottomEnd = if (mine) 18.dp else 4.dp))
                .background(if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)
        ) {
            if (image != null) AsyncImage(image, null, Modifier.size(200.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
            if (body.isNotBlank()) Text(body, color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface)
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(time, fontSize = 10.sp, color = if (mine) Color(0xB3FFFFFF) else MaterialTheme.colorScheme.onSurfaceVariant)
                status()
            }
        }
    }
}
