package com.vyro.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.twilio.audioswitch.AudioDevice
import com.vyro.app.Api
import com.vyro.app.LiveService
import com.vyro.app.apiMessage
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.audio.AudioSwitchHandler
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
import org.webrtc.RendererCommon

private fun hasLivePerms(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/**
 * عرض البث الحقيقي عبر LiveKit.
 * إصلاحات: توجيه الصوت للسماعة الخارجية (مش السماعة الصغيرة)، ضبط حجم الصورة وعكس الأمامية،
 * ربط الكاميرا بحدث النشر بدل مؤقت، تشخيص المايك والكاميرا، وحالة الاتصال الفعلية.
 */
@Composable
fun LiveVideoView(liveId: String, host: Boolean, micOn: Boolean, front: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(!host || hasLivePerms(ctx)) }
    var status by remember { mutableStateOf("جاري الاتصال بالبث...") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasLivePerms(ctx) }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }

    Box(modifier.background(Color.Black), Alignment.Center) {
        if (!granted) {
            Text("محتاج صلاحية الكاميرا والمايك عشان تبث", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
            return@Box
        }
        val lk = remember {
            val handler = AudioSwitchHandler(ctx.applicationContext).apply {
                preferredDeviceList = listOf(
                    AudioDevice.BluetoothHeadset::class.java, AudioDevice.WiredHeadset::class.java,
                    AudioDevice.Speakerphone::class.java, AudioDevice.Earpiece::class.java
                )
            }
            LiveKit.create(ctx.applicationContext, overrides = LiveKitOverrides(audioHandler = handler))
        }
        var renderer by remember { mutableStateOf<TextureViewRenderer?>(null) }
        var camTrack by remember { mutableStateOf<LocalVideoTrack?>(null) }
        var micState by remember { mutableStateOf(micOn) }
        var frontNow by remember { mutableStateOf(front) }
        val scope = rememberCoroutineScope()

        DisposableEffect(lk) {
            onDispose {
                if (host) LiveService.stop(ctx)
                try { lk.disconnect() } catch (e: Exception) { }
                try { lk.release() } catch (e: Exception) { }
            }
        }
        AndroidView(
            factory = { c ->
                TextureViewRenderer(c).also { v ->
                    lk.initVideoRenderer(v)
                    v.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                    v.setEnableHardwareScaler(true)
                    renderer = v
                }
            },
            update = { it.setMirror(host && frontNow) },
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
                        when (ev) {
                            is RoomEvent.TrackSubscribed -> { val t = ev.track; if (t is VideoTrack) t.addRenderer(r) }
                            is RoomEvent.LocalTrackPublished -> {
                                val t = ev.publication.track
                                if (t is VideoTrack) { t.addRenderer(r); camTrack = t as? LocalVideoTrack }
                            }
                            is RoomEvent.Reconnecting -> status = "الاتصال انقطع، بنحاول نرجّعه..."
                            is RoomEvent.Reconnected -> status = ""
                            is RoomEvent.Disconnected -> status = "انقطع الاتصال بالبث"
                            else -> {}
                        }
                    }
                }
                lk.connect(url, token)
                if (lk.state != Room.State.CONNECTED) throw IllegalStateException("connect_failed")
                if (host) {
                    lk.localParticipant.setMicrophoneEnabled(micOn)
                    lk.localParticipant.setCameraEnabled(true)
                    LiveService.start(ctx)
                    delay(1500)
                    val cam = lk.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track
                    if (cam is VideoTrack) { cam.addRenderer(r); camTrack = cam as? LocalVideoTrack }
                    if (!front) camTrack?.switchCamera()
                    val problems = mutableListOf<String>()
                    if (cam == null) problems.add("الكاميرا ما اشتغلتش. اتأكد إن مفيش تطبيق تاني بيستخدمها")
                    if (micOn && lk.localParticipant.getTrackPublication(Track.Source.MICROPHONE) == null) problems.add("المايك ما اشتغلش")
                    status = problems.joinToString(" • ")
                } else {
                    lk.remoteParticipants.values.forEach { p ->
                        (p.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack)?.addRenderer(r)
                    }
                    status = ""
                }
            } catch (e: Exception) {
                status = "البث المرئي مش متاح دلوقتي (${apiMessage(e)}). التعليقات والهدايا شغالة."
            }
        }
        if (host) Column(Modifier.align(Alignment.CenterEnd).padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(onClick = { frontNow = !frontNow; camTrack?.switchCamera() }, Modifier.clip(CircleShape).background(Color(0x66000000))) {
                Icon(Icons.Filled.FlipCameraAndroid, "قلب الكاميرا", tint = Color.White)
            }
            IconButton(onClick = {
                micState = !micState
                scope.launch { try { lk.localParticipant.setMicrophoneEnabled(micState) } catch (e: Exception) { } }
            }, Modifier.clip(CircleShape).background(Color(0x66000000))) {
                Icon(if (micState) Icons.Filled.Mic else Icons.Filled.MicOff, "المايك", tint = Color.White)
            }
        }
        if (status.isNotEmpty()) Text(
            status, color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 90.dp, start = 16.dp, end = 16.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(Color(0x99000000)).padding(10.dp)
        )
    }
}
