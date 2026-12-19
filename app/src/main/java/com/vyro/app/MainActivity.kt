package com.vyro.app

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
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vyro.app.ui.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VyroTheme { Root() } }
    }
}

@Composable
fun Root() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!Api.configured) {
            EmptyState("إعدادات Supabase ناقصة. أضف SUPABASE_URL و SUPABASE_ANON_KEY في GitHub Secrets ثم أعد البناء.")
            return@Surface
        }
        var loggedIn by remember { mutableStateOf(Api.loggedIn) }
        var ready by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        var attempt by remember { mutableIntStateOf(0) }

        LaunchedEffect(loggedIn, attempt) {
            ready = false; failure = null
            try {
                AppState.loadSettings()
                if (loggedIn) {
                    AppState.loadMe()
                    if (AppState.me == null) { Api.clearSession(); loggedIn = false }
                }
                ready = true
            } catch (e: Exception) {
                if (e is ApiError && e.code == 401) { Api.clearSession(); loggedIn = false } else failure = apiMessage(e)
            }
        }

        when {
            failure != null -> ErrorBox(failure!!) { attempt++ }
            !ready -> Spinner()
            AppState.maintenance && !AppState.isStaff -> EmptyState("التطبيق في وضع الصيانة حاليًا. هنرجع قريب.")
            !loggedIn -> AuthScreen { loggedIn = true }
            AppState.me?.banned == true -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("الحساب ده متوقف من الإدارة.")
                Spacer(Modifier.height(12.dp))
                Button(onClick = { Api.clearSession(); loggedIn = false }) { Text("تسجيل الخروج") }
            }
            else -> Shell(onLogout = { Api.clearSession(); AppState.me = null; loggedIn = false })
        }
    }
}

@Composable
fun Shell(onLogout: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Dest>() }
    val scope = rememberCoroutineScope()
    val open: (Dest) -> Unit = { stack.add(it) }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.isNotEmpty() || tab != 0) { if (stack.isNotEmpty()) back() else tab = 0 }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    val items = listOf(
                        Icons.Filled.Home to "الرئيسية", Icons.Filled.Search to "استكشف", Icons.Filled.AddCircle to "نشر",
                        Icons.Filled.Mail to "الرسائل", Icons.Filled.Person to "حسابي"
                    )
                    items.forEachIndexed { i, (icon, label) ->
                        NavigationBarItem(selected = tab == i, onClick = { tab = i; stack.clear() }, icon = { Icon(icon, label) }, label = { Text(label) })
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                val feedActive = stack.isEmpty()
                when (tab) {
                    0 -> HomeScreen(active = feedActive, open = open)
                    1 -> ExploreScreen(open)
                    2 -> CreateScreen { tab = 0 }
                    3 -> InboxScreen(open)
                    else -> ProfileScreen(Api.userId!!, open, null)
                }
            }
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
                    Dest.Wallet -> WalletScreen(back)
                    Dest.Settings -> SettingsScreen(open, back, onLogout)
                    Dest.Notifications -> NotificationsScreen(back)
                    Dest.EditProfile -> EditProfileScreen(back)
                }
            }
        }
    }
}
