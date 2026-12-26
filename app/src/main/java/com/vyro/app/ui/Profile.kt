@file:OptIn(androidx.media3.common.util.UnstableApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.vyro.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material.icons.filled.Image
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.rememberAsyncImagePainter
import com.vyro.app.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private class ProfileData(
    val p: Profile, val followers: Long, val following: Long, val posts: List<Post>, val saved: List<Post>, val isFollowing: Boolean,
    val extras: Extras, val pinned: List<Post>, val gallery: List<GalleryPhoto>, val stats: CreatorStats?
)

fun parseAccent(hex: String): Color = try { Color(android.graphics.Color.parseColor(hex)) } catch (e: Exception) { VPurple }

@Composable
private fun CoverVideo(url: String, onError: () -> Unit) {
    val ctx = LocalContext.current
    val exo = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            volume = 0f; repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(url)); prepare(); playWhenReady = true
        }
    }
    DisposableEffect(exo) {
        val l = object : Player.Listener { override fun onPlayerError(error: PlaybackException) { onError() } }
        exo.addListener(l)
        onDispose { exo.removeListener(l); exo.release() }
    }
    AndroidView(
        factory = { c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM; player = exo } },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun CoverView(prefs: PrefsDto, staticUrl: String?, accent: Color, modifier: Modifier) {
    val media = prefs.cover_media_url
    var videoFailed by remember(media) { mutableStateOf(false) }
    Box(modifier.background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.65f), MaterialTheme.colorScheme.surfaceVariant)))) {
        val staticPainter = if (staticUrl.isNullOrBlank()) null else rememberAsyncImagePainter(staticUrl)
        when {
            media != null && prefs.cover_kind == "video" && !videoFailed -> CoverVideo(media) { videoFailed = true }
            media != null && prefs.cover_kind == "gif" -> AsyncImage(media, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, error = staticPainter)
            media != null && prefs.cover_kind == "image" -> AsyncImage(media, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, error = staticPainter)
            !staticUrl.isNullOrBlank() -> AsyncImage(staticUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    GlassCard(modifier) {
        Text(value, fontWeight = FontWeight.Black, fontSize = 22.sp)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

@Composable
fun ProfileScreen(userId: String, open: (Dest) -> Unit, back: (() -> Unit)?, initialTab: Int = 0) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val me = Api.userId!!
    val mine = userId == me
    var reportOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(initialTab) }
    var pinTarget by remember { mutableStateOf<Post?>(null) }
    var achOpen by remember { mutableStateOf<AchDto?>(null) }
    var photoView by remember { mutableStateOf<GalleryPhoto?>(null) }
    var photoDelete by remember { mutableStateOf<GalleryPhoto?>(null) }
    var tickKey by remember { mutableIntStateOf(0) }
    var uploading by remember { mutableStateOf(false) }

    Load(key = "$userId#$tickKey", block = {
        val p = Api.list<Profile>("profiles?select=*&id=eq.$userId&limit=1").first()
        val followers = Api.count("follows?select=follower_id&followee_id=eq.$userId")
        val following = Api.count("follows?select=followee_id&follower_id=eq.$userId")
        val posts = Api.list<Post>("posts?select=*,$PROFILE_SEL&user_id=eq.$userId&status=eq.active&order=created_at.desc&limit=60")
        val saved = if (mine) Api.list<SavedRow>("saves?select=posts(*,$PROFILE_SEL)&order=created_at.desc&limit=60").mapNotNull { it.posts } else emptyList()
        val isF = !mine && Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.$me&followee_id=eq.$userId").isNotEmpty()
        val extras = try {
            Api.json.decodeFromString<Extras>(Api.rpc("get_profile_extras", buildJsonObject { put("p_user", userId) }))
        } catch (e: Exception) { Extras() }
        val pinIds = extras.pins.orEmpty()
        val pinned = if (pinIds.isEmpty()) emptyList()
        else Api.list<Post>("posts?select=*,$PROFILE_SEL&id=in.(${pinIds.joinToString(",")})&status=eq.active").sortedBy { pinIds.indexOf(it.id) }
        val gallery = try { Api.list<GalleryPhoto>("gallery_photos?select=*&user_id=eq.$userId&order=created_at.desc&limit=90") } catch (e: Exception) { emptyList() }
        val stats = if (mine) try { Api.json.decodeFromString<CreatorStats>(Api.rpc("my_creator_stats")) } catch (e: Exception) { null } else null
        ProfileData(p, followers, following, posts, saved, isF, extras, pinned, gallery, stats)
    }) { d, reload ->
        val p = d.p
        val ex = d.extras
        val accent = parseAccent(ex.prefs.accent)
        val bgBrush = when (ex.prefs.bg_style) {
            "gradient" -> Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), MaterialTheme.colorScheme.background))
            "solid" -> Brush.verticalGradient(listOf(accent.copy(alpha = 0.12f), accent.copy(alpha = 0.12f)))
            else -> Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background))
        }
        val pinnedIds = d.pinned.map { it.id }.toSet()
        val listLayout = ex.prefs.layout == "list"
        val cols = if (listLayout) 1 else 3
        val ratio = if (listLayout) 1.5f else 0.75f

        val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
            if (u != null) {
                persistRead(ctx, u); uploading = true
                scope.launch {
                    try {
                        val cr = ctx.contentResolver
                        val mime = cr.getType(u) ?: "image/jpeg"
                        val url = Api.upload(cr, u, mime, MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg")
                        Api.insert("gallery_photos", buildJsonObject { put("user_id", me); put("url", url) })
                        tickKey++
                    } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    uploading = false
                }
            }
        }

        if (ex.blocked) { StateScreen(Icons.Filled.People, "الحساب ده مش متاح"); return@Load }

        Box(Modifier.fillMaxSize().background(bgBrush)) {
            LazyVerticalGrid(GridCells.Fixed(cols), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth()) {
                        CoverView(ex.prefs, p.cover_url, accent, Modifier.fillMaxWidth().height(170.dp))
                        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(p.avatar_url, p.display_name.ifBlank { p.username }, 88.dp, Modifier.offset(y = (-44).dp))
                            Column(Modifier.offset(y = (-36).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                NameWithBadge(ProfileLite(p.username, p.display_name, p.avatar_url, p.verified))
                                Text("@${p.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (ex.online) Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                                    Spacer(Modifier.width(6.dp)); Text("متصل الآن", fontSize = 12.sp)
                                } else ex.last_seen?.let { Text("آخر ظهور ${it.shortDate()}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                if (p.bio.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(p.bio) }
                                if (!p.website.isNullOrBlank()) Text(p.website, color = VCyan)
                                ex.level?.let { lv ->
                                    Spacer(Modifier.height(8.dp))
                                    Text("المستوى ${lv.level} • ${lv.xp} XP", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    LinearProgressIndicator(
                                        progress = { ((lv.xp - lv.level_start).toFloat() / (lv.next_xp - lv.level_start).coerceAtLeast(1)).coerceIn(0f, 1f) },
                                        modifier = Modifier.width(180.dp).height(6.dp).clip(CircleShape), color = accent
                                    )
                                }
                                val achs = ex.achievements.orEmpty()
                                if (achs.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(achs) { a -> AssistChip(onClick = { achOpen = a }, label = { Text("${a.icon} ${a.title}", fontSize = 12.sp) }) }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                GlassCard(Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                        Stat("منشور", d.posts.size.toLong()) {}
                                        Stat("متابِع", d.followers) { open(Dest.FollowList(userId, true)) }
                                        Stat("بتابع", d.following) { open(Dest.FollowList(userId, false)) }
                                        Stat("إعجاب", d.posts.sumOf { it.likes_count }) {}
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                if (mine) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GradientButton("تعديل الملف الشخصي", { open(Dest.EditProfile) }, Modifier.weight(1f))
                                        GhostButton("المحفظة", { open(Dest.Wallet) }, Modifier.weight(1f))
                                    }
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(colors = ButtonDefaults.buttonColors(containerColor = accent), onClick = {
                                            scope.launch {
                                                try {
                                                    if (d.isFollowing) Api.remove("follows?follower_id=eq.$me&followee_id=eq.$userId")
                                                    else Api.insert("follows", buildJsonObject { put("follower_id", me); put("followee_id", userId) })
                                                    reload()
                                                } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                                            }
                                        }) { Text(if (d.isFollowing) "إلغاء المتابعة" else "متابعة") }
                                        OutlinedButton(onClick = { open(Dest.Chat(userId, p.display_name.ifBlank { p.username })) }) { Text("رسالة") }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                val tabs = if (mine) listOf("الفيديوهات", "الصور", "المحفوظات", "الإحصائيات") else listOf("الفيديوهات", "الصور")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(tabs.size) { i -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(tabs[i]) }) }
                                }
                            }
                        }
                    }
                }

                when (tab) {
                    0, 2 -> {
                        val shown = if (tab == 2) d.saved else (d.pinned + d.posts.filter { it.id !in pinnedIds }).filter { it.kind == "video" || it.id in pinnedIds }
                        if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(160.dp)) { EmptyState("مفيش منشورات") } }
                        itemsIndexed(shown, key = { _, x -> "t${tab}_${x.id}" }) { i, x ->
                            Box {
                                PostThumb(x, ratio, if (mine && tab == 0) ({ pinTarget = x }) else null) { open(Dest.Viewer(shown, i)) }
                                if (tab == 0 && x.id in pinnedIds) Text("📌", Modifier.align(Alignment.TopStart).padding(4.dp))
                            }
                        }
                    }
                    1 -> {
                        val imgs = d.posts.filter { it.kind == "image" }
                        if (mine) item(span = { GridItemSpan(maxLineSpan) }) {
                            GradientButton("+ إضافة صورة للمعرض", { pickPhoto.launch(arrayOf("image/*")) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), loading = uploading)
                        }
                        if (imgs.isEmpty() && d.gallery.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.height(160.dp)) { EmptyState(if (mine) "مفيش صور لسه" else "مفيش صور ظاهرة", Icons.Filled.Image) }
                        }
                        itemsIndexed(imgs, key = { _, x -> "img_${x.id}" }) { i, x -> PostThumb(x, ratio) { open(Dest.Viewer(imgs, i)) } }
                        items(d.gallery.size, key = { "g${d.gallery[it].id}" }) { i ->
                            val g = d.gallery[i]
                            Box(
                                Modifier.aspectRatio(ratio).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                                    .combinedClickable(onClick = { photoView = g }, onLongClick = { if (mine) photoDelete = g })
                            ) { AsyncImage(g.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                    }
                    else -> item(span = { GridItemSpan(maxLineSpan) }) {
                        val st = d.stats
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (st == null) EmptyState("مش قادر أحمّل الإحصائيات دلوقتي")
                            else {
                                Text("إحصائيات المبدع (محسوبة على السيرفر)", fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("المشاهدات", st.views.toString(), Modifier.weight(1f)); StatTile("الإعجابات", st.likes.toString(), Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("التعليقات", st.comments.toString(), Modifier.weight(1f)); StatTile("المشاركات", st.shares.toString(), Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("متابعين جدد (7 أيام)", "+${st.followers_7d}", Modifier.weight(1f)); StatTile("معدل التفاعل", "${st.engagement_rate}%", Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("منشورات (7 أيام)", st.posts_7d.toString(), Modifier.weight(1f)); StatTile("هدايا مستلمة", st.gifts_received.toString(), Modifier.weight(1f))
                                }
                                if (st.top_posts.isNotEmpty()) {
                                    Text("أفضل منشوراتك", fontWeight = FontWeight.Bold)
                                    st.top_posts.forEach { t ->
                                        GlassCard(Modifier.fillMaxWidth()) {
                                            Text(t.caption.ifBlank { "بدون وصف" })
                                            Text("${t.views} مشاهدة • ${t.likes} إعجاب", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(20.dp))
                            }
                        }
                    }
                }
            }
            if (back != null) IconButton(onClick = back, Modifier.align(Alignment.TopStart).padding(6.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Color.White) }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "خيارات", tint = Color.White) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("مشاركة الحساب") }, onClick = {
                        menu = false
                        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "${p.display_name.ifBlank { p.username }} (@${p.username}) على VYRO\nvyro://user/${p.username}") }
                        ctx.startActivity(Intent.createChooser(i, "مشاركة الحساب"))
                    })
                    DropdownMenuItem(text = { Text("نسخ رابط الحساب") }, onClick = {
                        menu = false
                        clipboard.setText(AnnotatedString("vyro://user/${p.username}")); toast(ctx, "اتنسخ الرابط")
                    })
                    if (mine) {
                        DropdownMenuItem(text = { Text("إعدادات الخصوصية") }, onClick = { menu = false; open(Dest.EditProfile) })
                        DropdownMenuItem(text = { Text("الإعدادات") }, onClick = { menu = false; open(Dest.Settings) })
                    } else {
                        DropdownMenuItem(text = { Text("إبلاغ") }, onClick = { menu = false; reportOpen = true })
                        DropdownMenuItem(text = { Text("حظر") }, onClick = {
                            menu = false
                            scope.launch {
                                try { Api.insert("blocks", buildJsonObject { put("blocker_id", me); put("blocked_id", userId) }); toast(ctx, "تم الحظر"); back?.invoke() }
                                catch (e: Exception) { toast(ctx, apiMessage(e)) }
                            }
                        })
                    }
                }
            }
        }

        pinTarget?.let { t ->
            val isPinned = t.id in pinnedIds
            AlertDialog(
                onDismissRequest = { pinTarget = null },
                title = { Text(if (isPinned) "إلغاء التثبيت؟" else "تثبيت المنشور؟") },
                text = { Text(if (isPinned) "هيرجع مكانه الطبيعي." else "تقدر تثبّت 3 منشورات كحد أقصى.") },
                confirmButton = {
                    TextButton(onClick = {
                        pinTarget = null
                        scope.launch {
                            try {
                                Api.rpc(if (isPinned) "unpin_post" else "pin_post", buildJsonObject { put("p_post", t.id) })
                                tickKey++
                            } catch (e: Exception) { toast(ctx, if ("max_pins" in e.message.orEmpty()) "وصلت للحد الأقصى: 3 منشورات مثبّتة" else apiMessage(e)) }
                        }
                    }) { Text(if (isPinned) "إلغاء التثبيت" else "تثبيت") }
                },
                dismissButton = { TextButton(onClick = { pinTarget = null }) { Text("إلغاء") } }
            )
        }
        achOpen?.let { a ->
            AlertDialog(
                onDismissRequest = { achOpen = null },
                title = { Text("${a.icon} ${a.title}") }, text = { Text(a.description) },
                confirmButton = { TextButton(onClick = { achOpen = null }) { Text("تمام") } }
            )
        }
        photoView?.let { g ->
            Dialog(onDismissRequest = { photoView = null }) { AsyncImage(g.url, null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) }
        }
        photoDelete?.let { g ->
            AlertDialog(
                onDismissRequest = { photoDelete = null },
                title = { Text("حذف الصورة من المعرض؟") },
                confirmButton = {
                    TextButton(onClick = {
                        photoDelete = null
                        scope.launch { try { Api.remove("gallery_photos?id=eq.${g.id}"); tickKey++ } catch (e: Exception) { toast(ctx, apiMessage(e)) } }
                    }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { photoDelete = null }) { Text("إلغاء") } }
            )
        }
    }
    if (reportOpen) ReportDialog("user", userId) { reportOpen = false }
}

@Composable
private fun Stat(label: String, n: Long, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
    Text(n.toString(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
}

@Composable
fun EditProfileScreen(back: () -> Unit) {
    Load(key = "myprefs", block = {
        try { Api.json.decodeFromString<Extras>(Api.rpc("get_profile_extras", buildJsonObject { put("p_user", Api.userId!!) })).prefs }
        catch (e: Exception) { PrefsDto() }
    }) { prefs, _ -> EditProfileBody(prefs, back) }
}

private val ACCENTS = listOf("#8B3DFF", "#D946EF", "#22D3EE", "#3B82F6", "#F59E0B", "#EF4444", "#22C55E")

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Switch(checked, onChange); Spacer(Modifier.width(10.dp)); Text(label)
    }
}

@Composable
fun EditProfileBody(initial: PrefsDto, back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = AppState.me!!
    var name by remember { mutableStateOf(me.display_name) }
    var bio by remember { mutableStateOf(me.bio) }
    var uname by remember { mutableStateOf(me.username) }
    var site by remember { mutableStateOf(me.website.orEmpty()) }
    var priv by remember { mutableStateOf(me.is_private) }
    var dm by remember { mutableStateOf(me.dm_policy) }
    var avatar by remember { mutableStateOf<Uri?>(null) }
    var cover by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var accent by remember { mutableStateOf(initial.accent) }
    var bgStyle by remember { mutableStateOf(initial.bg_style) }
    var layoutPref by remember { mutableStateOf(initial.layout) }
    var coverKind by remember { mutableStateOf(initial.cover_kind) }
    var coverUrl by remember { mutableStateOf(initial.cover_media_url) }
    var coverPicked by remember { mutableStateOf<Uri?>(null) }
    var sOnline by remember { mutableStateOf(initial.show_online) }
    var sSeen by remember { mutableStateOf(initial.show_last_seen) }
    var sPins by remember { mutableStateOf(initial.show_pins) }
    var sGallery by remember { mutableStateOf(initial.show_gallery) }
    var sLevel by remember { mutableStateOf(initial.show_level) }
    var sAch by remember { mutableStateOf(initial.show_achievements) }
    val pickAnimCover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { persistRead(ctx, u); coverPicked = u } }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) avatar = it }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) cover = it }

    suspend fun up(u: Uri): String {
        val cr = ctx.contentResolver
        val mime = cr.getType(u) ?: "image/jpeg"
        return Api.upload(cr, u, mime, MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg")
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("تعديل البروفايل", style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(avatar?.toString() ?: me.avatar_url, name, 72.dp)
            OutlinedButton(onClick = { pickAvatar.launch("image/*") }) { Text(if (avatar != null) "تم اختيار صورة" else "تغيير الصورة") }
            OutlinedButton(onClick = { pickCover.launch("image/*") }) { Text(if (cover != null) "تم اختيار غلاف" else "تغيير الغلاف") }
        }
        OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("الاسم") }, singleLine = true)
        OutlinedTextField(uname, { uname = it.lowercase() }, Modifier.fillMaxWidth(), label = { Text("اسم المستخدم") }, singleLine = true)
        OutlinedTextField(bio, { bio = it.take(150) }, Modifier.fillMaxWidth(), label = { Text("نبذة") }, minLines = 2)
        OutlinedTextField(site, { site = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("رابط (اختياري)") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(priv, { priv = it }); Spacer(Modifier.width(10.dp)); Text("حساب خاص (منشوراتك للمتابعين فقط)")
        }
        Text("مين يقدر يبعتلك رسايل؟")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("everyone" to "الكل", "followers" to "متابعيني", "none" to "حد").forEach { (k, t) ->
                FilterChip(selected = dm == k, onClick = { dm = k }, label = { Text(t) })
            }
        }
        Text("«متابعيني» = بس الناس اللي بتتابعك يقدروا يراسلوك.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("الغلاف المتحرك (فيديو أو GIF) — لو فشل بيظهر الغلاف العادي", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickAnimCover.launch(arrayOf("video/*", "image/gif", "image/*")) }) { Text(if (coverPicked != null) "تم الاختيار" else "اختار غلاف متحرك") }
            if (coverPicked != null || coverUrl != null) OutlinedButton(onClick = { coverPicked = null; coverUrl = null }) { Text("إزالة") }
        }
        Text("لون البروفايل", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ACCENTS.forEach { c ->
                Box(Modifier.size(if (accent == c) 40.dp else 32.dp).clip(CircleShape).background(parseAccent(c)).clickable { accent = c })
            }
        }
        Text("الخلفية", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("gradient" to "تدرّج", "solid" to "لون هادي", "dark" to "عادية").forEach { (k, t) -> FilterChip(selected = bgStyle == k, onClick = { bgStyle = k }, label = { Text(t) }) }
        }
        Text("شكل المنشورات", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("grid" to "شبكة", "list" to "قائمة").forEach { (k, t) -> FilterChip(selected = layoutPref == k, onClick = { layoutPref = k }, label = { Text(t) }) }
        }
        Text("الخصوصية", fontWeight = FontWeight.Bold)
        SwitchRow("إظهار «متصل الآن»", sOnline) { sOnline = it }
        SwitchRow("إظهار آخر ظهور", sSeen) { sSeen = it }
        SwitchRow("إظهار المنشورات المثبّتة", sPins) { sPins = it }
        SwitchRow("إظهار معرض الصور", sGallery) { sGallery = it }
        SwitchRow("إظهار المستوى والخبرة", sLevel) { sLevel = it }
        SwitchRow("إظهار الإنجازات", sAch) { sAch = it }
        GradientButton("حفظ", loading = busy, modifier = Modifier.fillMaxWidth(), onClick = {
            if (!Regex("^[a-z0-9_.]{3,24}$").matches(uname)) { toast(ctx, "اسم المستخدم 3-24 حرف إنجليزي أو أرقام أو _ ."); return@GradientButton }
            busy = true
            scope.launch {
                try {
                    Api.patch("profiles?id=eq.${me.id}", buildJsonObject {
                        put("display_name", name.trim()); put("username", uname); put("website", site.trim()); put("bio", bio.trim()); put("is_private", priv); put("dm_policy", dm)
                        avatar?.let { put("avatar_url", up(it)) }
                        cover?.let { put("cover_url", up(it)) }
                    })
                    var finalCover = coverUrl
                    coverPicked?.let { u ->
                        val mime = ctx.contentResolver.getType(u) ?: ""
                        coverKind = when { mime.startsWith("video") -> "video"; mime == "image/gif" -> "gif"; else -> "image" }
                        finalCover = up(u)
                    }
                    Api.rpc("save_profile_prefs", buildJsonObject {
                        put("p_accent", accent); put("p_bg", bgStyle); put("p_layout", layoutPref)
                        put("p_cover_kind", coverKind); put("p_cover_url", finalCover)
                        put("p_show_online", sOnline); put("p_show_last_seen", sSeen); put("p_show_pins", sPins)
                        put("p_show_gallery", sGallery); put("p_show_level", sLevel); put("p_show_achievements", sAch)
                    })
                    AppState.loadMe(); toast(ctx, "اتحفظ"); back()
                } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                busy = false
            }
        })
    }
}

@Composable
fun FollowListScreen(userId: String, followers: Boolean, open: (Dest) -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text(if (followers) "المتابِعون" else "بتابعهم", style = MaterialTheme.typography.titleLarge)
        }
        Load(key = "$userId$followers", block = {
            val col = if (followers) "follower_id" else "followee_id"
            val filter = if (followers) "followee_id" else "follower_id"
            Api.list<FollowEntry>("follows?select=follower_id,followee_id,profiles!$col(username,display_name,avatar_url,verified)&$filter=eq.$userId&order=created_at.desc&limit=200")
        }) { list, _ ->
            if (list.isEmpty()) EmptyState(if (followers) "مفيش متابعين لسه" else "مش بيتابع حد لسه", Icons.Filled.People)
            else LazyColumn {
                items(list, key = { it.follower_id + it.followee_id }) { f ->
                    val id = if (followers) f.follower_id else f.followee_id
                    Row(Modifier.fillMaxWidth().clickable { open(Dest.UserProfile(id)) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(f.profiles?.avatar_url, f.profiles.name(), 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            NameWithBadge(f.profiles)
                            Text("@${f.profiles?.username.orEmpty()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
