package com.vyro.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

sealed interface Dest {
    data class UserProfile(val id: String, val tab: Int = 0) : Dest
    data class Chat(val peerId: String, val peerName: String) : Dest
    data class Live(val room: LiveRoom, val host: Boolean, val mic: Boolean = true, val front: Boolean = true) : Dest
    data class Viewer(val posts: List<Post>, val index: Int) : Dest
    data class FollowList(val userId: String, val followers: Boolean) : Dest
    data class Stories(val groups: List<StoryGroup>, val index: Int) : Dest
    data object Accounts : Dest
    data object LiveSetup : Dest
    data object Wallet : Dest
    data object Settings : Dest
    data object Notifications : Dest
    data object EditProfile : Dest
}

object AppState {
    var me by mutableStateOf<Profile?>(null)
    var maintenance by mutableStateOf(false)
    var liveOn by mutableStateOf(true)
    var giftsOn by mutableStateOf(true)
    var uploadsOn by mutableStateOf(true)
    var topupInstructions by mutableStateOf("")
    var authError by mutableStateOf<String?>(null)
    var pendingProfile by mutableStateOf<String?>(null)
    var unreadNotifs by mutableStateOf(0L)
    var myFollowers by mutableStateOf(0L)

    val isStaff get() = me?.role in listOf("admin", "moderator", "support")

    suspend fun loadSettings() {
        for (s in Api.list<Setting>("app_settings?select=key,value")) {
            val p = s.value.jsonPrimitive
            when (s.key) {
                "maintenance" -> maintenance = p.booleanOrNull ?: false
                "feature_live" -> liveOn = p.booleanOrNull ?: true
                "feature_gifts" -> giftsOn = p.booleanOrNull ?: true
                "feature_uploads" -> uploadsOn = p.booleanOrNull ?: true
                "topup_instructions" -> topupInstructions = p.contentOrNull.orEmpty()
            }
        }
    }

    suspend fun loadMe() {
        me = Api.list<Profile>("profiles?select=*&id=eq.${Api.userId}&limit=1").firstOrNull()
        me?.let { SessionStore.updateInfo(it.id, it.username, it.display_name, it.avatar_url) }
    }
}
