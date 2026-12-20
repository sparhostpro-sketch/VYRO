package com.vyro.app.ui

import android.net.Uri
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
import com.vyro.app.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private class ProfileData(val p: Profile, val followers: Long, val following: Long, val posts: List<Post>, val saved: List<Post>, val isFollowing: Boolean)

@Composable
fun ProfileScreen(userId: String, open: (Dest) -> Unit, back: (() -> Unit)?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = Api.userId!!
    val mine = userId == me
    var reportOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var savedTab by remember { mutableStateOf(false) }

    Load(key = userId, block = {
        val p = Api.list<Profile>("profiles?select=*&id=eq.$userId&limit=1").first()
        val followers = Api.count("follows?select=follower_id&followee_id=eq.$userId")
        val following = Api.count("follows?select=followee_id&follower_id=eq.$userId")
        val posts = Api.list<Post>("posts?select=*,$PROFILE_SEL&user_id=eq.$userId&status=eq.active&order=created_at.desc&limit=60")
        val saved = if (mine) Api.list<SavedRow>("saves?select=posts(*,$PROFILE_SEL)&order=created_at.desc&limit=60").mapNotNull { it.posts } else emptyList()
        val isF = !mine && Api.list<FollowRow>("follows?select=followee_id&follower_id=eq.$me&followee_id=eq.$userId").isNotEmpty()
        ProfileData(p, followers, following, posts, saved, isF)
    }) { d, reload ->
        val p = d.p
        val shown = if (savedTab) d.saved else d.posts
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(3), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                item(span = { GridItemSpan(3) }) {
                    Column(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().height(150.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            if (!p.cover_url.isNullOrBlank()) AsyncImage(p.cover_url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(p.avatar_url, p.display_name.ifBlank { p.username }, 88.dp, Modifier.offset(y = (-44).dp))
                            Column(Modifier.offset(y = (-36).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                NameWithBadge(ProfileLite(p.username, p.display_name, p.avatar_url, p.verified))
                                Text("@${p.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (p.bio.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(p.bio) }
                                if (!p.website.isNullOrBlank()) Text(p.website, color = VCyan)
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                                    Stat("منشور", d.posts.size.toLong()) {}; Stat("متابِع", d.followers) { open(Dest.FollowList(userId, true)) }; Stat("بتابع", d.following) { open(Dest.FollowList(userId, false)) }
                                }
                                Spacer(Modifier.height(12.dp))
                                if (mine) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { open(Dest.EditProfile) }) { Text("تعديل البروفايل") }
                                        OutlinedButton(onClick = { open(Dest.Wallet) }) { Text("المحفظة") }
                                    }
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = {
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
                                if (mine) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(!savedTab, { savedTab = false }, { Text("منشوراتي") })
                                        FilterChip(savedTab, { savedTab = true }, { Text("المحفوظات") })
                                    }
                                }
                            }
                        }
                    }
                }
                if (shown.isEmpty()) item(span = { GridItemSpan(3) }) { Box(Modifier.height(160.dp)) { EmptyState("مفيش منشورات") } }
                itemsIndexed(shown, key = { _, x -> x.id }) { i, x -> PostThumb(x) { open(Dest.Viewer(shown, i)) } }
            }
            if (back != null) IconButton(onClick = back, Modifier.align(Alignment.TopStart).padding(6.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            if (mine) IconButton(onClick = { open(Dest.Settings) }, Modifier.align(Alignment.TopEnd).padding(6.dp)) { Icon(Icons.Filled.Settings, "الإعدادات") }
            else Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null) }
                DropdownMenu(menu, { menu = false }) {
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
    if (reportOpen) ReportDialog("user", userId) { reportOpen = false }
}

@Composable
private fun Stat(label: String, n: Long, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
    Text(n.toString(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
}

@Composable
fun EditProfileScreen(back: () -> Unit) {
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
