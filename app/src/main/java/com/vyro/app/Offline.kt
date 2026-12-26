package com.vyro.app

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class PendingPost(
    val id: String, val kind: String, val uri: String, val thumb: String? = null,
    val mime: String, val ext: String, val caption: String, val privacy: String
)

suspend fun publishPost(cr: ContentResolver, p: PendingPost) {
    val url = Api.upload(cr, Uri.parse(p.uri), p.mime, p.ext)
    val thumb = p.thumb?.let { Api.upload(cr, Uri.parse(it), "image/jpeg", "jpg") }
    val tags = Regex("#([\\p{L}\\p{N}_]+)").findAll(p.caption).map { it.groupValues[1].lowercase() }.distinct().toList()
    Api.insert("posts", buildJsonObject {
        put("user_id", Api.userId); put("kind", p.kind); put("media_url", url)
        if (thumb != null) put("thumb_url", thumb)
        put("caption", p.caption.trim()); put("privacy", p.privacy)
        put("hashtags", JsonArray(tags.map { JsonPrimitive(it) }))
    })
}

/** طابور المنشورات غير المرسلة: بيتحفظ على الجهاز وبيتعاد رفعه لما الاتصال يرجع. */
object Outbox {
    var items by mutableStateOf<List<PendingPost>>(emptyList())
    var busy by mutableStateOf(false)
    private var appCtx: Context? = null
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) { appCtx = ctx.applicationContext }

    /** كل حساب له طابور خاص بيه. */
    fun switchUser(uid: String?) {
        val c = appCtx
        if (c == null || uid == null) { prefs = null; items = emptyList(); return }
        prefs = c.getSharedPreferences("vyro_outbox_$uid", Context.MODE_PRIVATE)
        items = try { Api.json.decodeFromString(prefs?.getString("q", "[]") ?: "[]") } catch (e: Exception) { emptyList() }
    }

    private fun save() { prefs?.edit()?.putString("q", Api.json.encodeToString(items))?.apply() }
    fun add(p: PendingPost) { items = items + p; save() }
    fun remove(id: String) { items = items.filter { it.id != id }; save() }

    /** يرجّع عدد اللي اترفع بنجاح. */
    suspend fun flush(cr: ContentResolver): Int {
        if (busy || items.isEmpty()) return 0
        busy = true
        val owner = Api.userId
        var ok = 0
        try {
            for (p in items.toList()) {
                if (Api.userId != owner) break
                try { publishPost(cr, p); if (Api.userId == owner) remove(p.id); ok++ } catch (e: Exception) { break }
            }
        } finally { busy = false }
        return ok
    }
}
