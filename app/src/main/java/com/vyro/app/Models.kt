package com.vyro.app

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable data class ProfileLite(val username: String = "", val display_name: String = "", val avatar_url: String? = null, val verified: Boolean = false)

@Serializable data class Profile(
    val id: String, val username: String, val display_name: String = "", val avatar_url: String? = null, val cover_url: String? = null,
    val bio: String = "", val verified: Boolean = false, val banned: Boolean = false, val is_private: Boolean = false,
    val dm_policy: String = "everyone", val role: String = "user", val website: String? = null, val birth_year: Int? = null
)

@Serializable data class Post(
    val id: String, val user_id: String, val kind: String, val media_url: String, val thumb_url: String? = null, val caption: String = "",
    val hashtags: List<String> = emptyList(), val privacy: String = "public",
    val likes_count: Long = 0, val comments_count: Long = 0, val shares_count: Long = 0, val saves_count: Long = 0, val views_count: Long = 0,
    val created_at: String = "", val profiles: ProfileLite? = null
)

@Serializable data class Comment(val id: String, val post_id: String, val user_id: String, val body: String, val created_at: String = "", val profiles: ProfileLite? = null)
@Serializable data class Message(val id: String, val sender_id: String, val receiver_id: String, val body: String = "", val image_url: String? = null, val created_at: String = "")
@Serializable data class Gift(val id: Int, val name: String, val emoji: String, val price: Int, val active: Boolean = true)
@Serializable data class Wallet(val balance: Long = 0, val earnings: Long = 0)
@Serializable data class LedgerRow(val id: Long, val kind: String, val amount: Long, val bucket: String, val balance_after: Long, val created_at: String = "")
@Serializable data class CoinPackage(val id: Int, val name: String, val coins: Int, val price_egp: Double)
@Serializable data class TopupReq(val id: Long, val coins: Int, val price_egp: Double, val reference: String, val status: String, val created_at: String = "")
@Serializable data class LiveRoom(val id: String, val host_id: String, val title: String = "", val status: String = "live", val username: String = "", val display_name: String = "", val avatar_url: String? = null, val viewers: Long = 0)
@Serializable data class LiveComment(val id: String, val live_id: String, val user_id: String, val body: String, val created_at: String = "", val profiles: ProfileLite? = null)
@Serializable data class GiftLite(val name: String = "", val emoji: String = "🎁")
@Serializable data class GiftSend(val id: String, val sender_id: String, val receiver_id: String, val price: Int = 0, val created_at: String = "", val gifts: GiftLite? = null, val sender: ProfileLite? = null)
@Serializable data class Notif(val id: String, val type: String, val body: String = "", val read: Boolean = false, val created_at: String = "", val actor: ProfileLite? = null)
@Serializable data class Setting(val key: String, val value: JsonElement)
@Serializable data class FollowRow(val followee_id: String)
@Serializable data class IdRow(val post_id: String)

fun ProfileLite?.name(): String = this?.display_name?.ifBlank { this.username } ?: "مستخدم"

@Serializable data class SavedRow(val posts: Post? = null)

@Serializable data class Story(val id: String, val user_id: String, val kind: String, val media_url: String, val created_at: String = "", val profiles: ProfileLite? = null)
data class StoryGroup(val userId: String, val user: ProfileLite?, val items: List<Story>)
@Serializable data class FollowEntry(val follower_id: String = "", val followee_id: String = "", val profiles: ProfileLite? = null)
