package com.vyro.app.ui

import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vyro.app.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

const val MAX_UPLOAD = 50L * 1024 * 1024

@Composable
fun CreateScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var kind by remember { mutableStateOf("video") }
    var caption by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf("public") }
    var busy by remember { mutableStateOf(false) }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) { uri = u; kind = "video" } }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) { uri = u; kind = "image" } }

    if (!AppState.uploadsOn) { EmptyState("النشر متوقف مؤقتًا من الإدارة"); return }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("منشور جديد", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { pickVideo.launch("video/*") }) { Icon(Icons.Filled.Videocam, null); Spacer(Modifier.width(6.dp)); Text("فيديو") }
            OutlinedButton(onClick = { pickImage.launch("image/*") }) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(6.dp)); Text("صورة") }
        }
        uri?.let {
            AsyncImage(it, null, Modifier.fillMaxWidth().height(280.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop)
        }
        OutlinedTextField(caption, { caption = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("الوصف والهاشتاجات (#مثال)") }, minLines = 3)
        Text("الخصوصية")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("public" to "عام", "friends" to "أصدقاء", "private" to "خاص").forEach { (k, t) ->
                FilterChip(selected = privacy == k, onClick = { privacy = k }, label = { Text(t) })
            }
        }
        Text("الأصدقاء = ناس بتتابعوا بعض.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            enabled = uri != null && !busy,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            onClick = {
                val u = uri ?: return@Button
                busy = true
                scope.launch {
                    try {
                        val cr = ctx.contentResolver
                        val size = cr.openAssetFileDescriptor(u, "r")?.use { it.length } ?: -1L
                        if (size > MAX_UPLOAD) { toast(ctx, "حجم الملف أكبر من 50MB"); busy = false; return@launch }
                        val mime = cr.getType(u) ?: if (kind == "video") "video/mp4" else "image/jpeg"
                        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: if (kind == "video") "mp4" else "jpg"
                        val url = Api.upload(cr, u, mime, ext)
                        val tags = Regex("#([\\p{L}\\p{N}_]+)").findAll(caption).map { it.groupValues[1].lowercase() }.distinct().toList()
                        Api.insert("posts", buildJsonObject {
                            put("user_id", Api.userId); put("kind", kind); put("media_url", url)
                            put("caption", caption.trim()); put("privacy", privacy)
                            put("hashtags", JsonArray(tags.map { JsonPrimitive(it) }))
                        })
                        toast(ctx, "اتنشر")
                        uri = null; caption = ""
                        onDone()
                    } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    busy = false
                }
            }
        ) { if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text("نشر") }
    }
}
