package com.vyro.app

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

class ApiError(val code: Int, override val message: String) : Exception(message)

/** عميل Supabase (Auth + REST + Storage + RPC) بدون مكتبات خارجية. */
object Api {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    private val base = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anon = BuildConfig.SUPABASE_ANON_KEY
    private lateinit var prefs: SharedPreferences

    var userId: String? = null; private set
    var signedIn by mutableStateOf(false)
    var sessionExpired by mutableStateOf(false)
    private var accessToken: String? = null
    private var refreshToken: String? = null
    private var expiresAt = 0L

    val configured get() = base.startsWith("https://") && anon.isNotBlank()
    val loggedIn get() = userId != null && refreshToken != null

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("vyro_session", Context.MODE_PRIVATE)
        userId = prefs.getString("uid", null)
        accessToken = prefs.getString("at", null)
        refreshToken = prefs.getString("rt", null)
        expiresAt = prefs.getLong("exp", 0)
        signedIn = loggedIn
    }

    private fun persist() {
        prefs.edit().putString("uid", userId).putString("at", accessToken).putString("rt", refreshToken).putLong("exp", expiresAt).apply()
        signedIn = true
        sessionExpired = false
    }

    private fun saveSession(o: JsonObject) {
        accessToken = o["access_token"]!!.jsonPrimitive.content
        refreshToken = o["refresh_token"]!!.jsonPrimitive.content
        expiresAt = System.currentTimeMillis() / 1000 + (o["expires_in"]?.jsonPrimitive?.long ?: 3600)
        userId = o["user"]!!.jsonObject["id"]!!.jsonPrimitive.content
        persist()
    }

    fun clearSession(expired: Boolean = false) {
        userId = null; accessToken = null; refreshToken = null; expiresAt = 0
        prefs.edit().clear().apply()
        signedIn = false
        sessionExpired = expired
    }

    @Synchronized
    private fun refreshBlocking(): Boolean {
        val rt = refreshToken ?: return false
        val body = buildJsonObject { put("refresh_token", rt) }.toString().toRequestBody("application/json".toMediaType())
        return try {
            exec("POST", "/auth/v1/token?grant_type=refresh_token", body, emptyMap(), false).use { r ->
                val t = r.body?.string().orEmpty()
                if (r.isSuccessful) { saveSession(json.parseToJsonElement(t).jsonObject); true }
                else { if (r.code in 400..403) clearSession(expired = true); false }
            }
        } catch (e: Exception) { false }
    }

    private fun exec(method: String, path: String, body: RequestBody?, headers: Map<String, String>, useUser: Boolean): Response {
        val b = Request.Builder().url(base + path).header("apikey", anon)
        b.header("Authorization", "Bearer " + (if (useUser) accessToken ?: anon else anon))
        headers.forEach { (k, v) -> b.header(k, v) }
        b.method(method, body)
        return http.newCall(b.build()).execute()
    }

    private fun errMsg(t: String): String = try {
        val o = json.parseToJsonElement(t).jsonObject
        listOf("message", "msg", "error_description", "error").firstNotNullOfOrNull { o[it]?.jsonPrimitive?.contentOrNull } ?: t
    } catch (e: Exception) { t.ifBlank { "network_error" } }

    suspend fun request(method: String, path: String, headers: Map<String, String> = emptyMap(), auth: Boolean = true, body: () -> RequestBody?): String =
        withContext(Dispatchers.IO) {
            if (auth && refreshToken != null && expiresAt - System.currentTimeMillis() / 1000 < 60) refreshBlocking()
            try {
                var res = exec(method, path, body(), headers, auth)
                if (res.code == 401 && auth && refreshBlocking()) { res.close(); res = exec(method, path, body(), headers, auth) }
                res.use { r ->
                    val t = r.body?.string().orEmpty()
                    NetState.onSuccess()
                    if (!r.isSuccessful) throw ApiError(r.code, errMsg(t))
                    t
                }
            } catch (e: IOException) {
                NetState.onFailure()
                throw ApiError(0, "network_error")
            }
        }

    private fun jsonBody(s: String?): RequestBody? = s?.toRequestBody("application/json".toMediaType())

    suspend fun call(method: String, path: String, body: String? = null, headers: Map<String, String> = emptyMap(), auth: Boolean = true): String =
        request(method, path, headers, auth) {
            jsonBody(body) ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody(null)
        }

    // ---------- Auth ----------
    suspend fun signIn(email: String, password: String) {
        val b = buildJsonObject { put("email", email); put("password", password) }.toString()
        val t = call("POST", "/auth/v1/token?grant_type=password", b, auth = false)
        saveSession(json.parseToJsonElement(t).jsonObject)
    }

    /** يرجّع true لو الحساب اتفتح على طول، false لو لازم تأكيد الإيميل الأول. */
    suspend fun signUp(email: String, password: String, username: String, name: String, birthYear: Int): Boolean {
        val b = buildJsonObject {
            put("email", email); put("password", password)
            put("data", buildJsonObject { put("username", username); put("display_name", name); put("birth_year", birthYear) })
        }.toString()
        val t = call("POST", "/auth/v1/signup", b, auth = false)
        val o = json.parseToJsonElement(t).jsonObject
        return if (o.containsKey("access_token")) { saveSession(o); true } else false
    }

    suspend fun phoneSendOtp(phone: String) {
        call("POST", "/auth/v1/otp", buildJsonObject { put("phone", phone); put("create_user", true) }.toString(), auth = false)
    }

    suspend fun phoneVerify(phone: String, code: String) {
        val t = call("POST", "/auth/v1/verify", buildJsonObject { put("type", "sms"); put("phone", phone); put("token", code) }.toString(), auth = false)
        saveSession(json.parseToJsonElement(t).jsonObject)
    }

    suspend fun recover(email: String) {
        call("POST", "/auth/v1/recover", buildJsonObject { put("email", email) }.toString(), auth = false)
    }

    suspend fun updateUser(body: JsonObject) { call("PUT", "/auth/v1/user", body.toString()) }
    suspend fun signOutOthers() { call("POST", "/auth/v1/logout?scope=others") }

    fun oauthUrl(provider: String): String = "$base/auth/v1/authorize?provider=$provider&redirect_to=" + Uri.encode("vyro://auth-callback")

    /** يكمّل تسجيل الدخول الاجتماعي من رابط vyro://auth-callback. يرجّع رسالة خطأ أو null. */
    suspend fun completeOAuth(uri: Uri): String? {
        val raw = uri.fragment ?: uri.query ?: return "رد تسجيل الدخول مش مفهوم"
        val p = raw.split("&").mapNotNull {
            val i = it.indexOf('=')
            if (i < 0) null else Uri.decode(it.substring(0, i)) to Uri.decode(it.substring(i + 1).replace('+', ' '))
        }.toMap()
        p["error_description"]?.let { return it }
        val at = p["access_token"] ?: return "مجاش توكن من المزوّد. اتأكد إن المزوّد متفعّل في Supabase"
        val rt = p["refresh_token"] ?: return "مجاش توكن تجديد"
        accessToken = at; refreshToken = rt
        expiresAt = System.currentTimeMillis() / 1000 + (p["expires_in"]?.toLongOrNull() ?: 3600)
        val t = call("GET", "/auth/v1/user")
        userId = json.parseToJsonElement(t).jsonObject["id"]!!.jsonPrimitive.content
        persist()
        return null
    }

    suspend fun signOut() {
        try { call("POST", "/auth/v1/logout") } catch (_: Exception) {}
        clearSession()
    }

    // ---------- REST ----------
    suspend inline fun <reified T> list(path: String): List<T> = json.decodeFromString(call("GET", "/rest/v1/$path"))
    suspend fun insert(table: String, body: JsonObject) { call("POST", "/rest/v1/$table", body.toString(), mapOf("Prefer" to "return=minimal")) }
    suspend fun patch(path: String, body: JsonObject) { call("PATCH", "/rest/v1/$path", body.toString(), mapOf("Prefer" to "return=minimal")) }
    suspend fun remove(path: String) { call("DELETE", "/rest/v1/$path") }
    suspend fun rpc(name: String, args: JsonObject = JsonObject(emptyMap())): String = call("POST", "/rest/v1/rpc/$name", args.toString())

    /** عدّ الصفوف (path لازم يحتوي على select). */
    suspend fun count(path: String): Long = withContext(Dispatchers.IO) {
        exec("GET", "/rest/v1/$path", null, mapOf("Prefer" to "count=exact", "Range-Unit" to "items", "Range" to "0-0"), true).use { r ->
            val cr = r.header("Content-Range").orEmpty()
            cr.substringAfter('/', "0").toLongOrNull() ?: 0L
        }
    }

    // ---------- Storage ----------
    private class UriBody(val cr: ContentResolver, val uri: Uri, val type: MediaType?) : RequestBody() {
        override fun contentType() = type
        override fun contentLength(): Long = try { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L } catch (e: Exception) { -1L }
        override fun writeTo(sink: BufferedSink) { cr.openInputStream(uri)!!.use { sink.writeAll(it.source()) } }
    }

    /** يرفع ملف من الموبايل ويرجّع الرابط العام. */
    suspend fun upload(cr: ContentResolver, uri: Uri, mime: String, ext: String): String {
        val path = "$userId/${UUID.randomUUID()}.$ext"
        request("POST", "/storage/v1/object/media/$path") { UriBody(cr, uri, mime.toMediaType()) }
        return "$base/storage/v1/object/public/media/$path"
    }
}

fun apiMessage(e: Throwable): String {
    val m = (e as? ApiError)?.message ?: e.message.orEmpty()
    return when {
        "insufficient_balance" in m -> "رصيدك مش كفاية"
        "minor_not_allowed" in m -> "الخاصية دي متاحة للي عمرهم 18 سنة أو أكتر"
        "Invalid login" in m -> "الإيميل أو كلمة السر غلط"
        "already registered" in m -> "الإيميل ده مسجّل قبل كده"
        "Email not confirmed" in m -> "لازم تأكد الإيميل الأول"
        "bad_year" in m -> "سنة الميلاد غلط"
        "feature_off" in m -> "الخاصية دي متوقفة حاليًا"
        "too_many_pending" in m -> "عندك 3 طلبات شحن لسه معلقة"
        "row-level security" in m || "not_allowed" in m -> "مش مسموح بالعملية دي"
        "duplicate key" in m -> "العملية اتنفذت قبل كده"
        "UnknownHost" in m || "Unable to resolve" in m || "network_error" in m || "timeout" in m -> "مشكلة في الاتصال بالإنترنت"
        else -> m.take(120).ifBlank { "حصل خطأ غير متوقع" }
    }
}
