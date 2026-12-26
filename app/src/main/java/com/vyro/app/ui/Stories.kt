package com.vyro.app.ui

import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

class StoryPicker(val launch: () -> Unit, val uploading: Boolean)

@Composable
fun rememberStoryPicker(onDone: () -> Unit): StoryPicker {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var uploading by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            persistRead(ctx, u)
            uploading = true
            scope.launch {
                try {
                    val cr = ctx.contentResolver
                    val mime = cr.getType(u) ?: "image/jpeg"
                    val kind = if (mime.startsWith("video")) "video" else "image"
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: if (kind == "video") "mp4" else "jpg"
                    val url = Api.upload(cr, u, mime, ext)
                    Api.insert("stories", buildJsonObject { put("user_id", Api.userId); put("kind", kind); put("media_url", url) })
                    toast(ctx, "اتنشرت قصتك لمدة 24 ساعة"); onDone()
                } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                uploading = false
            }
        }
    }
    return StoryPicker({ pick.launch(arrayOf("image/*", "video/*")) }, uploading)
}

suspend fun loadStories(): List<StoryGroup> {
    val list = Api.list<Story>("stories?select=*,$PROFILE_SEL&order=created_at.asc&limit=200")
    val me = Api.userId
    val groups = list.groupBy { it.user_id }.map { (uid, items) -> StoryGroup(uid, items.first().profiles, items) }
    return groups.sortedByDescending { it.userId == me }
}

fun persistRead(ctx: android.content.Context, uri: Uri) {
    try { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
}

@Composable
fun StoriesRow(open: (Dest) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var groups by remember { mutableStateOf<List<StoryGroup>>(emptyList()) }
    LaunchedEffect(tick) { try { groups = loadStories() } catch (e: Exception) { } }

    val picker = rememberStoryPicker { tick++ }
    val uploading = picker.uploading
    val pick = picker

    LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(enabled = !uploading) { pick.launch() }) {
                Box(Modifier.size(62.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
                    if (uploading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.Add, "قصة", tint = MaterialTheme.colorScheme.primary)
                }
                Text("قصتك", fontSize = 11.sp)
            }
        }
        items(groups.size, key = { groups[it].userId }) { i ->
            val g = groups[i]
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { open(Dest.Stories(groups, i)) }) {
                Box(Modifier.size(66.dp).border(2.dp, BrandBrush, CircleShape).padding(3.dp)) {
                    Avatar(g.user?.avatar_url, g.user.name(), 60.dp)
                }
                Text(if (g.userId == Api.userId) "أنت" else g.user.name(), fontSize = 11.sp, maxLines = 1, modifier = Modifier.widthIn(max = 66.dp))
            }
        }
    }
}

@Composable
fun StoryViewer(groups: List<StoryGroup>, startIndex: Int, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var gi by remember { mutableIntStateOf(startIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0))) }
    var si by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    if (groups.isEmpty()) { close(); return }
    val group = groups[gi]
    val story = group.items[si.coerceIn(0, group.items.size - 1)]

    fun next() {
        if (si < group.items.size - 1) si++
        else if (gi < groups.size - 1) { gi++; si = 0 }
        else close()
    }
    fun prev() {
        if (si > 0) si-- else if (gi > 0) { gi--; si = 0 }
    }

    LaunchedEffect(gi, si) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(if (story.kind == "video") 12000 else 6000, easing = LinearEasing))
        next()
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (story.kind == "video") VideoPlayer(story.media_url, true)
        else AsyncImage(story.media_url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)

        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { prev() })
            Box(Modifier.weight(1f).fillMaxHeight().clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { next() })
        }

        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                group.items.forEachIndexed { i, _ ->
                    LinearProgressIndicator(
                        progress = { if (i < si) 1f else if (i == si) progress.value else 0f },
                        modifier = Modifier.weight(1f).height(3.dp), color = Color.White, trackColor = Color(0x55FFFFFF)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(group.user?.avatar_url, group.user.name(), 36.dp)
                Spacer(Modifier.width(8.dp))
                Text(group.user.name(), color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (group.userId == Api.userId) IconButton(onClick = {
                    scope.launch {
                        try { Api.remove("stories?id=eq.${story.id}"); toast(ctx, "اتحذفت"); close() } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    }
                }) { Icon(Icons.Filled.Delete, "حذف", tint = Color.White) }
                IconButton(onClick = close) { Icon(Icons.Filled.Close, "إغلاق", tint = Color.White) }
            }
        }
    }
}
