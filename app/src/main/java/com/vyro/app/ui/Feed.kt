@file:OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.vyro.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.vyro.app.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

const val PROFILE_SEL = "profiles!user_id(username,display_name,avatar_url,verified)"

suspend fun loadFeed(following: Boolean): List<Post> {
    val sel = "select=*,$PROFILE_SEL&status=eq.active"
    if (following) {
        val ids = Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.${Api.userId}").map { it.followee_id }
        if (ids.isEmpty()) return emptyList()
        return Api.list("posts?$sel&user_id=in.(${ids.joinToString(",")})&order=created_at.desc&limit=30")
    }
    return Api.list("posts?$sel&privacy=eq.public&order=created_at.desc&limit=30")
}

@Composable
fun HomeScreen(
    active: Boolean, open: (Dest) -> Unit, goExplore: () -> Unit, openDrawer: () -> Unit,
    section: Int, onSection: (Int) -> Unit
) {
    val onVideo = section == 1
    val fg = if (onVideo) Color.White else MaterialTheme.colorScheme.onBackground
    val mute = if (onVideo) Color(0xB3FFFFFF) else MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(top = if (onVideo) 0.dp else 52.dp)) {
            if (section == 0) StoriesRow(open)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (section) {
                    0 -> Load(key = "following", block = { loadFeed(true) }) { posts, _ ->
                        if (posts.isEmpty()) EmptyState("تابع ناس عشان تظهر منشوراتهم هنا", Icons.Filled.People) else PostPager(posts, 0, active, open)
                    }
                    1 -> Load(key = "foryou", block = { loadFeed(false) }) { posts, _ ->
                        if (posts.isEmpty()) EmptyState("لسه مفيش منشورات. كن أول واحد ينشر!", Icons.Filled.VideoLibrary) else PostPager(posts, 0, active, open)
                    }
                    else -> LiveListScreen(open)
                }
            }
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(if (onVideo) Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)) else SolidColor(Color.Transparent))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = openDrawer, Modifier.size(42.dp)) { Icon(Icons.Filled.Menu, "القائمة", tint = fg) }
            VyroLogo(26.dp)
            Spacer(Modifier.weight(1f))
            listOf("متابعة", "مقترحات", "مباشر").forEachIndexed { i, t ->
                Column(Modifier.clickable { onSection(i) }.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(t, color = if (section == i) fg else mute, fontWeight = if (section == i) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp)
                    Box(Modifier.padding(top = 3.dp).size(width = 18.dp, height = 2.dp).background(if (section == i) fg else Color.Transparent))
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = goExplore, Modifier.size(42.dp)) { Icon(Icons.Filled.Search, "بحث", tint = fg) }
        }
    }
}

@Composable
fun ViewerScreen(posts: List<Post>, index: Int, open: (Dest) -> Unit, back: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        PostPager(posts, index, true, open)
        IconButton(onClick = back, Modifier.align(Alignment.TopStart).padding(8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Color.White)
        }
    }
}

@Composable
fun PostPager(initial: List<Post>, startIndex: Int, active: Boolean, open: (Dest) -> Unit) {
    val posts = remember(initial) { mutableStateListOf<Post>().apply { addAll(initial) } }
    val liked = remember { mutableStateMapOf<String, Boolean>() }
    val saved = remember { mutableStateMapOf<String, Boolean>() }
    val following = remember { mutableStateMapOf<String, Boolean>() }
    val me = Api.userId!!
    LaunchedEffect(initial) {
        try {
            val ids = initial.joinToString(",") { it.id }
            Api.list<IdRow>("likes?select=post_id&post_id=in.($ids)").forEach { liked[it.post_id] = true }
            Api.list<IdRow>("saves?select=post_id&post_id=in.($ids)").forEach { saved[it.post_id] = true }
            Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.$me").forEach { following[it.followee_id] = true }
        } catch (_: Exception) {}
    }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, (posts.size - 1).coerceAtLeast(0))) { posts.size }
    VerticalPager(pager, Modifier.fillMaxSize().background(Color.Black)) { page ->
        if (page < posts.size) {
            PostCard(posts[page], isCurrent = pager.currentPage == page && active, liked, saved, following, open) { posts.removeAt(page) }
        }
    }
}

@Composable
fun PostCard(
    post: Post, isCurrent: Boolean,
    liked: MutableMap<String, Boolean>, saved: MutableMap<String, Boolean>, following: MutableMap<String, Boolean>,
    open: (Dest) -> Unit, onDeleted: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Api.userId!!
    var likeDelta by remember { mutableLongStateOf(0) }
    var saveDelta by remember { mutableLongStateOf(0) }
    var showComments by remember { mutableStateOf(false) }
    var showGifts by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var burst by remember { mutableStateOf<String?>(null) }
    var commentsCount by remember { mutableLongStateOf(post.comments_count) }
    val isMine = post.user_id == me

    LaunchedEffect(isCurrent) {
        if (isCurrent) try { Api.rpc("bump_view", buildJsonObject { put("p_id", post.id) }) } catch (_: Exception) {}
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (post.kind == "video") VideoPlayer(post.media_url, isCurrent)
        else AsyncImage(post.media_url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)

        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(260.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))

        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 16.dp, end = 84.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { open(Dest.UserProfile(post.user_id)) }) {
                Avatar(post.profiles?.avatar_url, post.profiles.name(), 40.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    NameWithBadge(post.profiles, Color.White)
                    Text("@${post.profiles?.username.orEmpty()}", color = Color(0xFFD0CCF0), fontSize = 12.sp)
                }
                if (!isMine && following[post.user_id] != true) {
                    Spacer(Modifier.width(10.dp))
                    AssistChip(onClick = {
                        following[post.user_id] = true
                        scope.launch {
                            try { Api.insert("follows", buildJsonObject { put("follower_id", me); put("followee_id", post.user_id) }) }
                            catch (e: Exception) { following[post.user_id] = false; toast(ctx, apiMessage(e)) }
                        }
                    }, label = { Text("متابعة", color = Color.White) })
                }
            }
            if (post.caption.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(post.caption, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Text("${post.views_count} مشاهدة", color = Color(0xFFB9B3D9), fontSize = 12.sp)
        }

        Column(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val isLiked = liked[post.id] == true
            ActionButton(Icons.Filled.Favorite, post.likes_count + likeDelta, if (isLiked) Color(0xFFFF4D6D) else Color.White) {
                val now = !isLiked
                liked[post.id] = now; likeDelta += if (now) 1 else -1
                scope.launch {
                    try {
                        if (now) Api.insert("likes", buildJsonObject { put("user_id", me); put("post_id", post.id) })
                        else Api.remove("likes?user_id=eq.$me&post_id=eq.${post.id}")
                    } catch (e: Exception) { liked[post.id] = !now; likeDelta += if (now) -1 else 1; toast(ctx, apiMessage(e)) }
                }
            }
            ActionButton(Icons.Filled.ChatBubble, commentsCount, Color.White) { showComments = true }
            val isSaved = saved[post.id] == true
            ActionButton(Icons.Filled.Bookmark, post.saves_count + saveDelta, if (isSaved) Color(0xFFFFC857) else Color.White) {
                val now = !isSaved
                saved[post.id] = now; saveDelta += if (now) 1 else -1
                scope.launch {
                    try {
                        if (now) Api.insert("saves", buildJsonObject { put("user_id", me); put("post_id", post.id) })
                        else Api.remove("saves?user_id=eq.$me&post_id=eq.${post.id}")
                    } catch (e: Exception) { saved[post.id] = !now; saveDelta += if (now) -1 else 1; toast(ctx, apiMessage(e)) }
                }
            }
            ActionButton(Icons.Filled.Share, post.shares_count, Color.White) {
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "${post.profiles.name()} على VYRO:\n${post.caption}\n${post.media_url}")
                }
                ctx.startActivity(Intent.createChooser(i, "مشاركة"))
                scope.launch { try { Api.rpc("bump_share", buildJsonObject { put("p_id", post.id) }) } catch (_: Exception) {} }
            }
            if (!isMine && AppState.giftsOn) ActionButton(Icons.Filled.CardGiftcard, null, Color(0xFFFFC857)) { showGifts = true }
            Box {
                ActionButton(Icons.Filled.MoreVert, null, Color.White) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    if (isMine) DropdownMenuItem(text = { Text("حذف المنشور") }, onClick = { menu = false; confirmDelete = true })
                    else {
                        DropdownMenuItem(text = { Text("إبلاغ") }, onClick = { menu = false; reportOpen = true })
                        DropdownMenuItem(text = { Text("حظر المستخدم") }, onClick = {
                            menu = false
                            scope.launch {
                                try {
                                    Api.insert("blocks", buildJsonObject { put("blocker_id", me); put("blocked_id", post.user_id) })
                                    toast(ctx, "تم الحظر"); onDeleted()
                                } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                            }
                        })
                    }
                }
            }
        }
        burst?.let { Box(Modifier.align(Alignment.Center)) { GiftBurst(it) { burst = null } } }
    }

    if (showComments) CommentsSheet(post, { showComments = false }) { commentsCount = it }
    if (showGifts) GiftSheet(post.user_id, post.id, null, { showGifts = false }) { g -> burst = g.emoji; showGifts = false }
    if (reportOpen) ReportDialog("post", post.id) { reportOpen = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("حذف المنشور؟") }, text = { Text("مش هتقدر ترجّعه تاني.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                scope.launch {
                    try { Api.remove("posts?id=eq.${post.id}"); toast(ctx, "اتحذف"); onDeleted() } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                }
            }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } }
    )
}

@Composable
fun ActionButton(icon: ImageVector, count: Long?, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onClick)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(34.dp))
        if (count != null) Text(count.toString(), color = Color.White, fontSize = 12.sp)
    }
}

@Composable
fun VideoPlayer(url: String, play: Boolean) {
    val ctx = LocalContext.current
    var failed by remember(url) { mutableStateOf(false) }
    var buffering by remember(url) { mutableStateOf(true) }
    val exo = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url)); repeatMode = Player.REPEAT_MODE_ONE; prepare()
        }
    }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onPlaybackStateChanged(state: Int) { buffering = state == Player.STATE_BUFFERING; if (state == Player.STATE_READY) failed = false }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l); exo.release() }
    }
    LaunchedEffect(play, exo) { exo.playWhenReady = play }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { c -> PlayerView(c).apply { useController = false; player = exo; setShutterBackgroundColor(android.graphics.Color.BLACK) } },
            modifier = Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { exo.playWhenReady = !exo.playWhenReady }
        )
        if (buffering && !failed && play) CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), color = Color.White, strokeWidth = 2.dp)
        if (failed) Box(Modifier.fillMaxSize().background(Color(0xCC000000)), Alignment.Center) {
            StateScreen(Icons.Filled.VideocamOff, "فشل تحميل الفيديو", "اتأكد من الاتصال وجرّب تاني", "إعادة المحاولة", {
                failed = false; buffering = true; exo.prepare(); exo.playWhenReady = play
            })
        }
    }
}

@Composable
fun GiftBurst(emoji: String, onEnd: () -> Unit) {
    val s = remember { Animatable(0.3f) }
    val a = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        coroutineScope {
            launch { s.animateTo(1.8f, tween(1200)) }
            launch { delay(700); a.animateTo(0f, tween(500)) }
        }
        onEnd()
    }
    Text(emoji, fontSize = 80.sp, modifier = Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value; alpha = a.value })
}

@Composable
fun CommentsSheet(post: Post, dismiss: () -> Unit, onCount: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Api.userId!!
    var items by remember { mutableStateOf<List<Comment>?>(null) }
    var text by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        try {
            val r = Api.list<Comment>("comments?select=*,$PROFILE_SEL&post_id=eq.${post.id}&order=created_at.asc&limit=100")
            items = r; onCount(r.size.toLong())
        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
    }
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 520.dp).padding(horizontal = 16.dp)) {
            Text("التعليقات", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.weight(1f)) {
                val list = items
                if (list == null) Spinner()
                else if (list.isEmpty()) EmptyState("كن أول من يعلّق")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.id }) { c ->
                        Row(verticalAlignment = Alignment.Top) {
                            Avatar(c.profiles?.avatar_url, c.profiles.name(), 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                NameWithBadge(c.profiles)
                                Text(c.body)
                            }
                            if (c.user_id == me || post.user_id == me) IconButton(onClick = {
                                scope.launch { try { Api.remove("comments?id=eq.${c.id}"); tick++ } catch (e: Exception) { toast(ctx, apiMessage(e)) } }
                            }) { Icon(Icons.Filled.Delete, "حذف", Modifier.size(18.dp)) }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                OutlinedTextField(text, { text = it.take(500) }, Modifier.weight(1f), placeholder = { Text("اكتب تعليق...") }, maxLines = 3)
                IconButton(onClick = {
                    val t = text.trim()
                    if (t.isNotEmpty()) scope.launch {
                        try {
                            Api.insert("comments", buildJsonObject { put("post_id", post.id); put("user_id", me); put("body", t) })
                            text = ""; tick++
                        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, "إرسال", tint = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

@Composable
fun GiftSheet(receiverId: String, postId: String?, liveId: String?, dismiss: () -> Unit, onSent: (Gift) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var gifts by remember { mutableStateOf<List<Gift>?>(null) }
    var balance by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    val keys = remember { mutableMapOf<Int, String>() }
    LaunchedEffect(Unit) {
        try {
            gifts = Api.list("gifts?select=*&active=eq.true&order=price.asc")
            balance = Api.list<Wallet>("wallets?select=balance,earnings&user_id=eq.${Api.userId}").firstOrNull()?.balance ?: 0
        } catch (e: Exception) { toast(ctx, apiMessage(e)); dismiss() }
    }
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("الهدايا", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("رصيدك: ${balance ?: "..."} V-Coins", color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(12.dp))
            val list = gifts
            if (list == null) Box(Modifier.height(160.dp)) { Spinner() }
            else LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { g ->
                    Column(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = !busy) {
                                busy = true
                                val key = keys.getOrPut(g.id) { UUID.randomUUID().toString() }
                                scope.launch {
                                    try {
                                        Api.rpc("send_gift", buildJsonObject {
                                            put("p_receiver", receiverId); put("p_gift", g.id)
                                            if (postId != null) put("p_post", postId) else put("p_post", null as String?)
                                            if (liveId != null) put("p_live", liveId) else put("p_live", null as String?)
                                            put("p_key", key)
                                        })
                                        keys.remove(g.id); onSent(g)
                                    } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                                    busy = false
                                }
                            }.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(g.emoji, fontSize = 34.sp)
                        Text(g.name, fontSize = 13.sp)
                        Text("${g.price} 🪙", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun ReportDialog(type: String, targetId: String, dismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val reasons = listOf("سبام أو إعلان مزعج", "محتوى غير لائق", "عنف أو كراهية", "تحرش أو تنمر", "حساب قاصر في خطر", "سبب آخر")
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("سبب الإبلاغ") },
        text = {
            Column {
                reasons.forEach { r ->
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                Api.insert("reports", buildJsonObject { put("reporter_id", Api.userId); put("target_type", type); put("target_id", targetId); put("reason", r) })
                                toast(ctx, "وصل بلاغك للإدارة")
                            } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                            dismiss()
                        }
                    }) { Text(r) }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = dismiss) { Text("إلغاء") } }
    )
}

@Composable
fun PostThumb(post: Post, ratio: Float = 0.75f, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.aspectRatio(ratio).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
    ) {
        AsyncImage(post.thumb_url ?: post.media_url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (post.kind == "video") Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp))
        Text("♥ ${post.likes_count}", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp))
    }
}
