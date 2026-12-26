package com.vyro.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vyro.app.*
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.launch

private fun clean(q: String) = q.replace(Regex("[,()*%\"'\\\\]"), "").trim()

object SearchHistory {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("vyro_search_${Api.userId}", Context.MODE_PRIVATE)
    fun list(ctx: Context): List<String> = try { Api.json.decodeFromString(prefs(ctx).getString("h", "[]") ?: "[]") } catch (e: Exception) { emptyList() }
    fun add(ctx: Context, q: String) {
        if (q.isBlank()) return
        val l = (listOf(q) + list(ctx).filter { it != q }).take(10)
        prefs(ctx).edit().putString("h", Api.json.encodeToString(l)).apply()
    }
    fun clear(ctx: Context) { prefs(ctx).edit().remove("h").apply() }
}

private class ExploreData(val tags: List<TagRow>, val people: List<SuggestedUser>, val lives: List<LiveRoom>, val videos: List<Post>, val photos: List<Post>)

private suspend fun loadExplore(): ExploreData {
    val sel = "select=*,$PROFILE_SEL&status=eq.active&privacy=eq.public"
    val tags = try { Api.json.decodeFromString<List<TagRow>>(Api.rpc("trending_hashtags")) } catch (e: Exception) { emptyList() }
    val people = try { Api.json.decodeFromString<List<SuggestedUser>>(Api.rpc("suggested_users")) } catch (e: Exception) { emptyList() }
    val lives = try { Api.list<LiveRoom>("live_rooms?select=*&status=eq.live&order=started_at.desc&limit=10") } catch (e: Exception) { emptyList() }
    val videos = Api.list<Post>("posts?$sel&kind=eq.video&order=likes_count.desc,created_at.desc&limit=18")
    val photos = Api.list<Post>("posts?$sel&kind=eq.image&order=likes_count.desc,created_at.desc&limit=18")
    return ExploreData(tags, people, lives, videos, photos)
}

@Composable
private fun GridRows(posts: List<Post>, open: (Dest) -> Unit) {
    posts.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 1.5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            row.forEach { p -> Box(Modifier.weight(1f)) { PostThumb(p) { open(Dest.Viewer(posts, posts.indexOf(p))) } } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun SectionTitle(t: String) = Text(t, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))

@Composable
fun ExploreScreen(open: (Dest) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    var history by remember { mutableStateOf(SearchHistory.list(ctx)) }
    var users by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var tagHits by remember { mutableStateOf<List<String>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var exploreTags by remember { mutableStateOf<List<TagRow>>(emptyList()) }
    var retry by remember { mutableIntStateOf(0) }
    val followed = remember { mutableStateListOf<String>() }
    val q = clean(query)
    val isTag = q.startsWith("#")

    LaunchedEffect(q, filter, retry) {
        if (q.isEmpty()) { users = emptyList(); posts = emptyList(); tagHits = emptyList(); searching = false; searchError = null; return@LaunchedEffect }
        delay(300)
        searching = true; searchError = null
        try {
            val sel = "select=*,$PROFILE_SEL&status=eq.active&privacy=eq.public"
            if (isTag) {
                val tag = q.removePrefix("#").lowercase()
                users = emptyList()
                tagHits = exploreTags.map { it.tag }.filter { it.contains(tag, true) }.take(8)
                posts = Api.list("posts?$sel&hashtags=cs.{$tag}&order=created_at.desc&limit=30")
            } else {
                users = if (filter == 0 || filter == 1) Api.list("profiles?select=*&or=(username.ilike.*$q*,display_name.ilike.*$q*)&limit=20") else emptyList()
                tagHits = if (filter == 0 || filter == 4) exploreTags.map { it.tag }.filter { it.contains(q, true) }.take(8) else emptyList()
                val kind = when (filter) { 2 -> "&kind=eq.video"; 3 -> "&kind=eq.image"; else -> "" }
                posts = if (filter == 0 || filter == 2 || filter == 3) Api.list("posts?$sel$kind&caption=ilike.*$q*&order=likes_count.desc&limit=30") else emptyList()
            }
        } catch (e: Exception) { searchError = apiMessage(e) }
        searching = false
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true, shape = RoundedCornerShape(18.dp),
            placeholder = { Text("ابحث: مستخدمين، فيديوهات، صور، #هاشتاج") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "مسح") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { SearchHistory.add(ctx, query.trim()); history = SearchHistory.list(ctx) })
        )
        if (q.isNotEmpty() && !isTag) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val names = listOf("الكل", "مستخدمون", "فيديوهات", "صور", "هاشتاجات")
            items(names.size) { i -> FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(names[i]) }) }
        }

        if (q.isNotEmpty()) {
            when {
                searchError != null && users.isEmpty() && posts.isEmpty() -> ErrorBox(searchError!!) { retry++ }
                searching && users.isEmpty() && posts.isEmpty() && tagHits.isEmpty() -> Spinner("جاري البحث")
                users.isEmpty() && posts.isEmpty() && tagHits.isEmpty() -> StateScreen(Icons.Filled.SearchOff, "مفيش نتائج", "جرّب كلمات تانية")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (tagHits.isNotEmpty()) item {
                        LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(tagHits) { t -> AssistChip(onClick = { query = "#$t"; SearchHistory.add(ctx, "#$t"); history = SearchHistory.list(ctx) }, label = { Text("#$t") }) }
                        }
                    }
                    if (users.isNotEmpty()) {
                        item { SectionTitle("مستخدمون") }
                        items(users, key = { it.id }) { u ->
                            Row(
                                Modifier.fillMaxWidth().clickable { SearchHistory.add(ctx, query.trim()); open(Dest.UserProfile(u.id)) }.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Avatar(u.avatar_url, u.display_name.ifBlank { u.username }, 46.dp)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    NameWithBadge(ProfileLite(u.username, u.display_name, u.avatar_url, u.verified))
                                    Text("@${u.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (posts.isNotEmpty()) {
                        item { SectionTitle(if (isTag) "منشورات $q" else "منشورات") }
                        item { GridRows(posts, open) }
                    }
                }
            }
        } else {
            Load(key = "explore", block = { loadExplore().also { exploreTags = it.tags } }) { d, _ ->
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (history.isNotEmpty()) item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("سجل البحث", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { SearchHistory.clear(ctx); history = emptyList() }) { Text("مسح") }
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(history) { h -> AssistChip(onClick = { query = h }, label = { Text(h) }, leadingIcon = { Icon(Icons.Filled.History, null, Modifier.size(16.dp)) }) }
                        }
                    }
                    if (d.lives.isNotEmpty()) {
                        item { SectionTitle("بث مباشر الآن") }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(d.lives, key = { it.id }) { r ->
                                    Box(
                                        Modifier.size(width = 140.dp, height = 180.dp).clip(RoundedCornerShape(18.dp))
                                            .background(Brush.linearGradient(listOf(Color(0xFF3B1E7A), Color(0xFF1B2A6B))))
                                            .clickable { open(Dest.Live(r, r.host_id == Api.userId)) }
                                    ) {
                                        Avatar(r.avatar_url, r.display_name.ifBlank { r.username }, 64.dp, Modifier.align(Alignment.Center))
                                        Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(8.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFE11D48)).padding(horizontal = 6.dp, vertical = 1.dp))
                                        Text("${r.viewers} 👁  ${r.title.ifBlank { r.username }}", color = Color.White, fontSize = 11.sp, maxLines = 1,
                                            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (d.tags.isNotEmpty()) {
                        item { SectionTitle("هاشتاجات رائجة") }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(d.tags) { t -> AssistChip(onClick = { query = "#${t.tag}" }, label = { Text("#${t.tag}  ${t.cnt}") }) }
                            }
                        }
                    }
                    if (d.people.isNotEmpty()) {
                        item { SectionTitle("حسابات مقترحة") }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(d.people, key = { it.id }) { u ->
                                    GlassCard(Modifier.width(140.dp)) {
                                        Column(Modifier.fillMaxWidth().clickable { open(Dest.UserProfile(u.id)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                            Avatar(u.avatar_url, u.display_name.ifBlank { u.username }, 64.dp)
                                            Spacer(Modifier.height(6.dp))
                                            NameWithBadge(ProfileLite(u.username, u.display_name, u.avatar_url, u.verified))
                                            Text("${u.followers} متابِع", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        val done = u.id in followed
                                        GradientButton(if (done) "تمت المتابعة" else "متابعة", {
                                            if (!done) {
                                                followed.add(u.id)
                                                scope.launch {
                                                    try { Api.insert("follows", buildJsonObject { put("follower_id", Api.userId); put("followee_id", u.id) }) }
                                                    catch (e: Exception) { followed.remove(u.id); toast(ctx, apiMessage(e)) }
                                                }
                                            }
                                        }, Modifier.fillMaxWidth().height(38.dp), enabled = !done)
                                    }
                                }
                            }
                        }
                    }
                    if (d.videos.isNotEmpty()) { item { SectionTitle("فيديوهات رائجة") }; item { GridRows(d.videos, open) } }
                    if (d.photos.isNotEmpty()) { item { SectionTitle("صور") }; item { GridRows(d.photos, open) } }
                    if (d.videos.isEmpty() && d.photos.isEmpty() && d.tags.isEmpty() && d.people.isEmpty() && d.lives.isEmpty())
                        item { Box(Modifier.height(300.dp)) { EmptyState("لسه مفيش محتوى للاستكشاف", Icons.Filled.Explore) } }
                }
            }
        }
    }
}
