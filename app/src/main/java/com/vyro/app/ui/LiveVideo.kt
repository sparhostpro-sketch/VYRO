package com.vyro.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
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
import io.livekit.android.room.track.LocalVideoTrack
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
fun LiveVideoView(liveId: String, host: Boolean, micOn: Boolean, front: Boolean, modifier: Modifier = Modifier) {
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
        var camTrack by remember { mutableStateOf<LocalVideoTrack?>(null) }
        var micState by remember { mutableStateOf(micOn) }
        val scope = rememberCoroutineScope()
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
                    lk.localParticipant.setMicrophoneEnabled(micOn)
                    lk.localParticipant.setCameraEnabled(true)
                    delay(1000)
                    val cam = lk.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track
                    (cam as? VideoTrack)?.addRenderer(r)
                    if (!front) (cam as? LocalVideoTrack)?.switchCamera()
                    camTrack = cam as? LocalVideoTrack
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
        if (host && status.isEmpty()) Column(Modifier.align(Alignment.CenterEnd).padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(onClick = { camTrack?.switchCamera() }, Modifier.clip(CircleShape).background(Color(0x66000000))) { Icon(Icons.Filled.FlipCameraAndroid, "قلب الكاميرا", tint = Color.White) }
            IconButton(onClick = {
                micState = !micState
                scope.launch { try { lk.localParticipant.setMicrophoneEnabled(micState) } catch (e: Exception) { } }
            }, Modifier.clip(CircleShape).background(Color(0x66000000))) { Icon(if (micState) Icons.Filled.Mic else Icons.Filled.MicOff, "المايك", tint = Color.White) }
        }
        if (status.isNotEmpty()) Text(
            status, color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
        )
    }
}
