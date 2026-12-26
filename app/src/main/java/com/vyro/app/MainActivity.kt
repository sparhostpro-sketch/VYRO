package com.vyro.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.vyro.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntentLink(intent)
        setContent { VyroTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentLink(intent)
    }

    private fun handleIntentLink(i: Intent?) {
        val d = i?.data ?: return
        if (d.scheme != "vyro") return
        if (d.host == "user") { AppState.pendingProfile = d.lastPathSegment; return }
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
        val ver = Api.sessionVersion
        var ready by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        var attempt by remember { mutableIntStateOf(0) }

        LaunchedEffect(signedIn, ver, attempt) {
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
            Api.addingAccount -> AuthScreen(onCancel = { Api.addingAccount = false }) { }
            AppState.maintenance && !AppState.isStaff -> StateScreen(Icons.Filled.Build, "التطبيق تحت الصيانة", "هنرجع قريب، شكرًا لصبرك")
            !signedIn -> AuthScreen { }
            AppState.me?.banned == true -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("الحساب ده متوقف من الإدارة.")
                Spacer(Modifier.height(12.dp))
                GradientButton("تسجيل الخروج", { Api.clearSession() }, Modifier.width(200.dp))
            }
            AppState.me?.birth_year == null -> CompleteProfileScreen { }
            else -> key(ver) { Shell() }
        }
    }
}

@Composable
fun Shell() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var section by remember { mutableIntStateOf(1) }
    val stack = remember { mutableStateListOf<Dest>() }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var about by remember { mutableStateOf(false) }
    val open: (Dest) -> Unit = { stack.add(it) }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    BackHandler(enabled = stack.isNotEmpty() || tab != 0) { if (stack.isNotEmpty()) back() else tab = 0 }
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    LaunchedEffect(Unit) {
        while (true) {
            try { Api.rpc("touch_presence") } catch (e: Exception) { }
            try { AppState.unreadNotifs = Api.count("notifications?select=id&user_id=eq.${Api.userId}&read=eq.false") } catch (e: Exception) { }
            try { AppState.myFollowers = Api.count("follows?select=follower_id&followee_id=eq.${Api.userId}") } catch (e: Exception) { }
            delay(45000)
        }
    }
    val pendingLink = AppState.pendingProfile
    LaunchedEffect(pendingLink) {
        val u = pendingLink ?: return@LaunchedEffect
        AppState.pendingProfile = null
        try {
            val id = Api.list<IdOnly>("profiles?select=id&username=eq.${u.lowercase()}&limit=1").firstOrNull()?.id
            if (id != null) stack.add(Dest.UserProfile(id)) else toast(ctx, "الحساب ده مش موجود")
        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
    }
    val net = NetState.net
    val pending = Outbox.items.size
    LaunchedEffect(net, pending) {
        if (net == Net.ONLINE && pending > 0 && !Outbox.busy) { delay(1500); Outbox.flush(ctx.contentResolver) }
    }

    fun go(i: Int) { tab = i; stack.clear() }
    fun handle(a: DrawerAction) {
        val me = Api.userId ?: return
        when (a) {
            DrawerAction.HOME, DrawerAction.VIDEOS -> { go(0); section = 1 }
            DrawerAction.EXPLORE -> go(1)
            DrawerAction.LIVE -> { go(0); section = 2 }
            DrawerAction.MESSAGES -> go(3)
            DrawerAction.NOTIFICATIONS -> { stack.clear(); open(Dest.Notifications) }
            DrawerAction.PROFILE -> go(4)
            DrawerAction.CREATOR -> go(2)
            DrawerAction.STATS -> { stack.clear(); open(Dest.UserProfile(me, 3)) }
            DrawerAction.SAVED -> { stack.clear(); open(Dest.UserProfile(me, 2)) }
            DrawerAction.ACHIEVEMENTS -> { stack.clear(); open(Dest.UserProfile(me, 0)) }
            DrawerAction.WALLET -> open(Dest.Wallet)
            DrawerAction.SETTINGS -> open(Dest.Settings)
            DrawerAction.PRIVACY -> open(Dest.EditProfile)
            DrawerAction.ABOUT -> about = true
            DrawerAction.ACCOUNTS -> open(Dest.Accounts)
            DrawerAction.ADD_ACCOUNT ->
                if (SessionStore.accounts.size >= SessionStore.MAX) toast(ctx, "وصلت للحد الأقصى: ${SessionStore.MAX} حسابات") else Api.addingAccount = true
            DrawerAction.LOGOUT -> scope.launch { Api.signOutAccount(me) }
            DrawerAction.LOGOUT_ALL -> scope.launch { Api.signOutAll() }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = stack.isEmpty() || drawerState.isOpen,
        drawerContent = {
            VyroDrawerSheet(
                onAction = { act -> scope.launch { drawerState.close() }; handle(act) },
                onSwitch = { uid -> scope.launch { drawerState.close() }; Api.switchTo(uid) }
            )
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                NetBanner()
                Api.accountNotice?.let { n ->
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { Api.accountNotice = null }) { Text("تمام") }
                    }
                }
                if (pending > 0) {
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)).padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (Outbox.busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(if (Outbox.busy) "  جاري رفع المنشورات..." else "فيه $pending منشور مستني الرفع", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        if (!Outbox.busy) TextButton(onClick = {
                            scope.launch { val n = Outbox.flush(ctx.contentResolver); toast(ctx, if (n > 0) "اترفع $n" else "لسه مش قادر يرفع، جرّب بعدين") }
                        }) { Text("إعادة المحاولة") }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val feedActive = stack.isEmpty() && !drawerState.isOpen
                    when (tab) {
                        0 -> HomeScreen(feedActive, open, { go(1) }, { scope.launch { drawerState.open() } }, section) { section = it }
                        1 -> ExploreScreen(open)
                        2 -> CreateScreen { tab = 0 }
                        3 -> InboxScreen(open)
                        else -> ProfileScreen(Api.userId!!, open, null)
                    }
                }
                VyroNavBar(tab) { go(it) }
            }

            AnimatedContent(
                targetState = stack.lastOrNull(),
                transitionSpec = { (fadeIn() + slideInVertically { it / 6 }) togetherWith fadeOut() },
                label = "overlay"
            ) { d ->
                if (d != null) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when (d) {
                        is Dest.UserProfile -> ProfileScreen(d.id, open, back, d.tab)
                        is Dest.Chat -> ChatScreen(d.peerId, d.peerName, back) { open(Dest.UserProfile(it)) }
                        is Dest.Live -> LiveRoomScreen(d.room, d.host, d.mic, d.front, back)
                        is Dest.Viewer -> ViewerScreen(d.posts, d.index, open, back)
                        is Dest.FollowList -> FollowListScreen(d.userId, d.followers, open, back)
                        is Dest.Stories -> StoryViewer(d.groups, d.index, back)
                        Dest.Accounts -> AccountsScreen(back)
                        Dest.LiveSetup -> LiveSetupScreen(back) { room, mic, front -> back(); open(Dest.Live(room, true, mic, front)) }
                        Dest.Wallet -> WalletScreen(back)
                        Dest.Settings -> SettingsScreen(open, back) { }
                        Dest.Notifications -> NotificationsScreen(back)
                        Dest.EditProfile -> EditProfileScreen(back)
                    }
                }
            }
        }
    }

    if (about) AlertDialog(
        onDismissRequest = { about = false },
        title = { Text("حول VYRO") },
        text = { Text("VYRO ${BuildConfig.VERSION_NAME}\\nمنصة تواصل اجتماعي: فيديوهات قصيرة، بث مباشر، رسائل، وهدايا.") },
        confirmButton = { TextButton(onClick = { about = false }) { Text("تمام") } }
    )
}

@Composable
private fun VyroNavBar(tab: Int, onTab: (Int) -> Unit) {
    Surface(
        tonalElevation = 3.dp, shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically
        ) {
            NavItem(Icons.Filled.Home, "الرئيسية", tab == 0) { onTab(0) }
            NavItem(Icons.Filled.Explore, "استكشف", tab == 1) { onTab(1) }
            Box(
                Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(BrandBrush).clickable { onTab(2) },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Add, "إنشاء", tint = Color.White, modifier = Modifier.size(30.dp)) }
            NavItem(Icons.Filled.Mail, "الرسائل", tab == 3) { onTab(3) }
            NavItem(Icons.Filled.Person, "حسابي", tab == 4) { onTab(4) }
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "navTint")
    val scale by animateFloatAsState(if (selected) 1.15f else 1f, label = "navScale")
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp).graphicsLayer { scaleX = scale; scaleY = scale })
        Text(label, color = tint, fontSize = 11.sp)
        Box(Modifier.padding(top = 2.dp).size(width = if (selected) 16.dp else 0.dp, height = 3.dp).clip(CircleShape).background(tint))
    }
}
