package com.vyro.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.vyro.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAuthIntent(intent)
        setContent { VyroTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(i: Intent?) {
        val d = i?.data ?: return
        if (d.scheme != "vyro") return
        lifecycleScope.launch {
            AppState.authError = try { Api.completeOAuth(d) } catch (e: Exception) { apiMessage(e) }
        }
    }
}

@Composable
fun Root() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!Api.configured) {
            StateScreen(Icons.Filled.Build, "إعدادات Supabase ناقصة", "أضف SUPABASE_URL و SUPABASE_ANON_KEY في GitHub Secrets ثم أعد البناء.")
            return@Surface
        }
        val signedIn = Api.signedIn
        var ready by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        var attempt by remember { mutableIntStateOf(0) }

        LaunchedEffect(signedIn, attempt) {
            ready = false; failure = null
            try {
                AppState.loadSettings()
                if (signedIn) {
                    AppState.loadMe()
                    if (AppState.me == null) Api.clearSession(expired = true)
                }
                ready = true
            } catch (e: Exception) {
                if (e is ApiError && e.code == 401) Api.clearSession(expired = true) else failure = apiMessage(e)
            }
        }
        val net = NetState.net
        LaunchedEffect(net) { if (net == Net.ONLINE && failure != null) attempt++ }

        when {
            failure != null -> ErrorBox(failure!!) { attempt++ }
            !ready -> StateScreen(Icons.Filled.Sync, "جاري الاتصال بالخادم", "لحظات...")
            AppState.maintenance && !AppState.isStaff -> StateScreen(Icons.Filled.Build, "التطبيق تحت الصيانة", "هنرجع قريب، شكرًا لصبرك")
            !signedIn -> AuthScreen { }
            AppState.me?.banned == true -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("الحساب ده متوقف من الإدارة.")
                Spacer(Modifier.height(12.dp))
                GradientButton("تسجيل الخروج", { Api.clearSession() }, Modifier.width(200.dp))
            }
            AppState.me?.birth_year == null -> CompleteProfileScreen { }
            else -> Shell(onLogout = { Api.clearSession(); AppState.me = null })
        }
    }
}

@Composable
fun Shell(onLogout: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Dest>() }
    val scope = rememberCoroutineScope()
    val open: (Dest) -> Unit = { stack.add(it) }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.isNotEmpty() || tab != 0) { if (stack.isNotEmpty()) back() else tab = 0 }

    LaunchedEffect(Unit) {
        while (true) {
            try { Api.rpc("touch_presence") } catch (e: Exception) { }
            delay(60000)
        }
    }

    val net = NetState.net
    val pending = Outbox.items.size
    LaunchedEffect(net, pending) {
        if (net == Net.ONLINE && pending > 0 && !Outbox.busy) { delay(1500); Outbox.flush(ctx.contentResolver) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            NetBanner()
            if (pending > 0) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (Outbox.busy) "جاري رفع المنشورات المعلّقة..." else "فيه $pending منشور مستني الرفع", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    if (!Outbox.busy) TextButton(onClick = {
                        scope.launch { val n = Outbox.flush(ctx.contentResolver); toast(ctx, if (n > 0) "اترفع $n" else "لسه مش قادر يرفع، جرّب بعدين") }
                    }) { Text("إعادة المحاولة") }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val feedActive = stack.isEmpty()
                when (tab) {
                    0 -> HomeScreen(active = feedActive, open = open, goExplore = { tab = 1 })
                    1 -> ExploreScreen(open)
                    2 -> CreateScreen { tab = 0 }
                    3 -> InboxScreen(open)
                    else -> ProfileScreen(Api.userId!!, open, null)
                }
            }
            VyroNavBar(tab) { tab = it; stack.clear() }
        }

        AnimatedContent(
            targetState = stack.lastOrNull(),
            transitionSpec = { (fadeIn() + slideInVertically { it / 6 }) togetherWith fadeOut() },
            label = "overlay"
        ) { d ->
            if (d != null) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when (d) {
                    is Dest.UserProfile -> ProfileScreen(d.id, open, back)
                    is Dest.Chat -> ChatScreen(d.peerId, d.peerName, back)
                    is Dest.Live -> LiveRoomScreen(d.room, d.host, back)
                    is Dest.Viewer -> ViewerScreen(d.posts, d.index, open, back)
                    is Dest.FollowList -> FollowListScreen(d.userId, d.followers, open, back)
                    is Dest.Stories -> StoryViewer(d.groups, d.index, back)
                    Dest.Wallet -> WalletScreen(back)
                    Dest.Settings -> SettingsScreen(open, back, onLogout)
                    Dest.Notifications -> NotificationsScreen(back)
                    Dest.EditProfile -> EditProfileScreen(back)
                }
            }
        }
    }
}

@Composable
private fun VyroNavBar(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically
    ) {
        NavItem(Icons.Filled.Home, "الرئيسية", tab == 0) { onTab(0) }
        NavItem(Icons.Filled.Explore, "استكشف", tab == 1) { onTab(1) }
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(BrandBrush).clickable { onTab(2) },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Add, "نشر", tint = Color.White, modifier = Modifier.size(30.dp)) }
        NavItem(Icons.Filled.Mail, "الرسائل", tab == 3) { onTab(3) }
        NavItem(Icons.Filled.Person, "حسابي", tab == 4) { onTab(4) }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp))
        Text(label, color = tint, fontSize = 11.sp)
    }
}
