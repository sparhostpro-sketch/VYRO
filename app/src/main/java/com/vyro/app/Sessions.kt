package com.vyro.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class Account(
    val userId: String, val accessToken: String, val refreshToken: String, val expiresAt: Long,
    val username: String = "", val displayName: String = "", val avatarUrl: String? = null
)

/** تخزين الجلسات المتعددة، مشفّر بـ Android Keystore (AES-256). مفيش كلمات سر بتتخزّن أبدًا. */
object SessionStore {
    const val MAX = 10
    private var prefs: SharedPreferences? = null
    var accounts by mutableStateOf<List<Account>>(emptyList()); private set
    var activeId by mutableStateOf<String?>(null); private set
    val active: Account? get() = accounts.firstOrNull { it.userId == activeId }

    private fun open(ctx: Context): SharedPreferences {
        val key = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return EncryptedSharedPreferences.create(
            ctx, "vyro_secure_sessions", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun init(ctx: Context) {
        prefs = try { open(ctx) } catch (e: Exception) {
            try { ctx.deleteSharedPreferences("vyro_secure_sessions"); open(ctx) } catch (e2: Exception) { null }
        }
        val p = prefs
        accounts = try { Api.json.decodeFromString(p?.getString("accounts", "[]") ?: "[]") } catch (e: Exception) { emptyList() }
        activeId = p?.getString("active", null)

        // ترحيل الجلسة القديمة غير المشفّرة (لو موجودة) ثم مسحها
        val old = ctx.getSharedPreferences("vyro_session", Context.MODE_PRIVATE)
        val ouid = old.getString("uid", null)
        val ort = old.getString("rt", null)
        if (accounts.isEmpty() && ouid != null && ort != null) {
            accounts = listOf(Account(ouid, old.getString("at", "") ?: "", ort, old.getLong("exp", 0)))
            activeId = ouid
        }
        if (old.all.isNotEmpty()) old.edit().clear().apply()
        if (activeId == null || accounts.none { it.userId == activeId }) activeId = accounts.firstOrNull()?.userId
        save()
    }

    private fun save() {
        prefs?.edit()?.putString("accounts", Api.json.encodeToString(accounts))?.putString("active", activeId)?.apply()
    }

    fun upsert(a: Account, makeActive: Boolean) {
        accounts = if (accounts.any { it.userId == a.userId }) accounts.map { if (it.userId == a.userId) a else it } else accounts + a
        if (makeActive) activeId = a.userId
        save()
    }

    fun setActive(id: String?) { activeId = id; save() }

    fun remove(id: String) {
        accounts = accounts.filter { it.userId != id }
        if (activeId == id) activeId = accounts.firstOrNull()?.userId
        save()
    }

    fun updateTokens(id: String, at: String, rt: String, exp: Long) {
        accounts = accounts.map { if (it.userId == id) it.copy(accessToken = at, refreshToken = rt, expiresAt = exp) else it }
        save()
    }

    fun updateInfo(id: String, username: String, name: String, avatar: String?) {
        val cur = accounts.firstOrNull { it.userId == id } ?: return
        if (cur.username == username && cur.displayName == name && cur.avatarUrl == avatar) return
        accounts = accounts.map { if (it.userId == id) it.copy(username = username, displayName = name, avatarUrl = avatar) else it }
        save()
    }

    fun clear() { accounts = emptyList(); activeId = null; save() }
}
