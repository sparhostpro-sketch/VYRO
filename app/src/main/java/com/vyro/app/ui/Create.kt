package com.vyro.app.ui

import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vyro.app.*
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
private fun CreateCard(icon: ImageVector, title: String, sub: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassCard(modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(BrandBrush), Alignment.Center) { Icon(icon, null, tint = androidx.compose.ui.graphics.Color.White) }
        Spacer(Modifier.height(10.dp))
        Text(title, fontWeight = FontWeight.Bold)
        Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun CreateScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var studio by remember { mutableStateOf<StudioState?>(null) }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var caption by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf("public") }
    var busy by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf(Drafts.list(ctx)) }
    val story = rememberStoryPicker { onDone() }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            persistRead(ctx, u)
            val d = mediaDuration(ctx, u)
            if (d <= 0) toast(ctx, "مش قادر أقرأ الفيديو ده")
            else studio = StudioState().also { it.clips.add(ClipState(u.toString(), d, 0, d)) }
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { persistRead(ctx, u); imageUri = u }
    }

    if (!AppState.uploadsOn) { StateScreen(Icons.Filled.Block, "النشر متوقف مؤقتًا من الإدارة"); return }
    val s = studio
    if (s != null) { StudioScreen(s, { studio = null; drafts = Drafts.list(ctx) }, { studio = null; onDone() }); return }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("إنشاء", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CreateCard(Icons.Filled.Videocam, "إنشاء فيديو", "اختار فيديو وعدّله وانشره", Modifier.weight(1f)) { pickVideo.launch(arrayOf("video/*")) }
            CreateCard(Icons.Filled.PhotoCamera, "نشر صورة", "صورة بوصف وهاشتاجات", Modifier.weight(1f)) { pickImage.launch(arrayOf("image/*")) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CreateCard(Icons.Filled.AutoStories, "إنشاء قصة", if (story.uploading) "جاري الرفع..." else "صورة أو فيديو لمدة 24 ساعة", Modifier.weight(1f)) { if (!story.uploading) story.launch() }
            CreateCard(Icons.Filled.ContentCut, "استوديو المونتاج", "قص ودمج ونصوص وموسيقى", Modifier.weight(1f)) { studio = StudioState() }
        }

        imageUri?.let { u ->
            AsyncImage(u, null, Modifier.fillMaxWidth().height(280.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop)
            OutlinedTextField(caption, { caption = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("الوصف والهاشتاجات (#مثال)") }, minLines = 3)
            Text("الجمهور")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("public" to "الكل", "friends" to "الأصدقاء", "private" to "أنا فقط").forEach { (k, t) ->
                    FilterChip(selected = privacy == k, onClick = { privacy = k }, label = { Text(t) })
                }
            }
            GradientButton("نشر الصورة", {
                busy = true
                scope.launch {
                    val mime = ctx.contentResolver.getType(u) ?: "image/jpeg"
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
                    Outbox.add(PendingPost(UUID.randomUUID().toString(), "image", u.toString(), null, mime, ext, caption, privacy))
                    val n = Outbox.flush(ctx.contentResolver)
                    toast(ctx, if (n > 0) "اتنشر" else "اتحفظ وهيترفع لما الاتصال يرجع")
                    busy = false; imageUri = null; caption = ""; onDone()
                }
            }, Modifier.fillMaxWidth(), loading = busy)
        }

        if (drafts.isNotEmpty()) {
            Text("المسودات", fontWeight = FontWeight.Bold)
            drafts.forEach { d ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Movie, null)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.caption.ifBlank { "مسودة بدون وصف" }, maxLines = 1)
                            Text("${d.clips.size} مقطع", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { studio = StudioState.from(d) }) { Text("فتح") }
                        IconButton(onClick = { Drafts.delete(ctx, d.id); drafts = Drafts.list(ctx) }) { Icon(Icons.Filled.Delete, "حذف") }
                    }
                }
            }
        }
    }
}
