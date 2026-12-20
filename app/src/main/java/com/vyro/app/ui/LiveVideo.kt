package com.vyro.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.vyro.app.Api
import com.vyro.app.apiMessage
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private fun hasLivePerms(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** عرض البث الحقيقي بصوت وصورة عبر LiveKit. لو الخدمة مش متفعّلة، الغرفة بتفضل شغالة بالتعليقات والهدايا. */
@Composable
fun LiveVideoView(liveId: String, host: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(!host || hasLivePerms(ctx)) }
    var status by remember { mutableStateOf("جاري الاتصال بالبث...") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> granted = r.values.all { it } }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }

    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black), Alignment.Center) {
        if (!granted) {
            Text("محتاج صلاحية الكاميرا والمايك عشان تبث", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
            return@Box
        }
        val lk = remember { LiveKit.create(ctx.applicationContext) }
        var renderer by remember { mutableStateOf<TextureViewRenderer?>(null) }
        DisposableEffect(lk) {
            onDispose {
                try { lk.disconnect() } catch (e: Exception) { }
                try { lk.release() } catch (e: Exception) { }
            }
        }
        AndroidView(
            factory = { c -> TextureViewRenderer(c).also { lk.initVideoRenderer(it); renderer = it } },
            modifier = Modifier.fillMaxSize()
        )
        LaunchedEffect(renderer) {
            val r = renderer ?: return@LaunchedEffect
            try {
                val body = buildJsonObject { put("live_id", liveId) }.toString()
                val resp = Api.json.parseToJsonElement(Api.call("POST", "/functions/v1/livekit-token", body)).jsonObject
                val token = resp["token"]!!.jsonPrimitive.content
                val url = resp["url"]!!.jsonPrimitive.content
                launch {
                    lk.events.events.collect { ev ->
                        if (ev is RoomEvent.TrackSubscribed) {
                            val t = ev.track
                            if (t is VideoTrack) t.addRenderer(r)
                        }
                    }
                }
                lk.connect(url, token)
                if (lk.state != Room.State.CONNECTED) throw IllegalStateException("connect_failed")
                if (host) {
                    lk.localParticipant.setMicrophoneEnabled(true)
                    lk.localParticipant.setCameraEnabled(true)
                    delay(1000)
                    (lk.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack)?.addRenderer(r)
                } else {
                    lk.remoteParticipants.values.forEach { p ->
                        (p.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack)?.addRenderer(r)
                    }
                }
                status = ""
            } catch (e: Exception) {
                status = "البث المرئي مش متاح دلوقتي (${apiMessage(e)}). التعليقات والهدايا شغالة."
            }
        }
        if (status.isNotEmpty()) Text(
            status, color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
        )
    }
}
