package com.vyro.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vyro.app.*
import kotlinx.coroutines.delay

private fun clean(q: String) = q.replace(Regex("[,()*%\"'\\\\]"), "").trim()

@Composable
fun ExploreScreen(open: (Dest) -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var posts by remember { mutableStateOf<List<Post>?>(null) }
    val sel = "select=*,$PROFILE_SEL&status=eq.active"

    LaunchedEffect(query) {
        delay(350)
        val q = clean(query)
        try {
            if (q.isEmpty()) {
                users = emptyList()
                posts = Api.list("posts?$sel&privacy=eq.public&order=likes_count.desc,created_at.desc&limit=30")
            } else if (q.startsWith("#")) {
                users = emptyList()
                val tag = q.removePrefix("#").lowercase()
                posts = Api.list("posts?$sel&hashtags=cs.{$tag}&order=created_at.desc&limit=30")
            } else {
                posts = emptyList()
                users = Api.list("profiles?select=*&or=(username.ilike.*$q*,display_name.ilike.*$q*)&limit=20")
            }
        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("ابحث عن مستخدم أو #هاشتاج") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }
        )
        Spacer(Modifier.height(10.dp))
        if (users.isNotEmpty()) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(users, key = { it.id }) { u ->
                    Row(Modifier.fillMaxWidth().clickable { open(Dest.UserProfile(u.id)) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(u.avatar_url, u.display_name.ifBlank { u.username }, 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            NameWithBadge(ProfileLite(u.username, u.display_name, u.avatar_url, u.verified))
                            Text("@${u.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            val list = posts
            when {
                list == null -> Spinner()
                list.isEmpty() -> EmptyState(if (query.isBlank()) "مفيش منشورات لسه" else "مفيش نتائج")
                else -> LazyVerticalGrid(GridCells.Fixed(3), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(list, key = { _, p -> p.id }) { i, p -> PostThumb(p) { open(Dest.Viewer(list, i)) } }
                }
            }
        }
    }
}
