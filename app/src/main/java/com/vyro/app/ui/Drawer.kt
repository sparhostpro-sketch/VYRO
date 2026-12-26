package com.vyro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vyro.app.*

enum class DrawerAction {
    HOME, EXPLORE, VIDEOS, LIVE, MESSAGES, NOTIFICATIONS, PROFILE, CREATOR, STATS, SAVED, WALLET,
    ACHIEVEMENTS, SETTINGS, PRIVACY, ABOUT, ACCOUNTS, ADD_ACCOUNT, LOGOUT, LOGOUT_ALL
}

@Composable
private fun DItem(icon: ImageVector, label: String, badge: Long = 0, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Icon(icon, null) },
        badge = { if (badge > 0) Badge { Text(if (badge > 99) "99+" else badge.toString()) } },
        selected = false,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

@Composable
fun VyroDrawerSheet(onAction: (DrawerAction) -> Unit, onSwitch: (String) -> Unit) {
    val me = AppState.me
    var accountsOpen by remember { mutableStateOf(false) }
    ModalDrawerSheet {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f)) {
                item {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onAction(DrawerAction.PROFILE) }) {
                            Avatar(me?.avatar_url, me?.display_name?.ifBlank { me.username }.orEmpty(), 62.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                NameWithBadge(ProfileLite(me?.username.orEmpty(), me?.display_name.orEmpty(), me?.avatar_url, me?.verified == true))
                                Text("@${me?.username.orEmpty()}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                Text("${AppState.myFollowers} متابِع", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        GhostButton("فتح الملف الشخصي", { onAction(DrawerAction.PROFILE) }, Modifier.fillMaxWidth().height(42.dp))
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { accountsOpen = !accountsOpen }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.SwitchAccount, null)
                        Spacer(Modifier.width(12.dp))
                        Text("الحسابات (${SessionStore.accounts.size}/${SessionStore.MAX})", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Icon(if (accountsOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                    }
                }
                if (accountsOpen) {
                    items(SessionStore.accounts.size) { i ->
                        val a = SessionStore.accounts[i]
                        val active = a.userId == SessionStore.activeId
                        Row(
                            Modifier.fillMaxWidth().clickable { if (!active) onSwitch(a.userId) }.padding(horizontal = 28.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(a.avatarUrl, a.displayName.ifBlank { a.username.ifBlank { "؟" } }, 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.displayName.ifBlank { a.username.ifBlank { "حساب" } }, maxLines = 1)
                                Text("@${a.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                            if (active) Icon(Icons.Filled.CheckCircle, "نشط", tint = Color(0xFF22C55E))
                        }
                    }
                    item { DItem(Icons.Filled.PersonAdd, "إضافة حساب") { onAction(DrawerAction.ADD_ACCOUNT) } }
                    item { DItem(Icons.Filled.ManageAccounts, "إدارة الحسابات") { onAction(DrawerAction.ACCOUNTS) } }
                }
                item { HorizontalDivider(Modifier.padding(vertical = 6.dp)) }
                item { DItem(Icons.Filled.Home, "الرئيسية") { onAction(DrawerAction.HOME) } }
                item { DItem(Icons.Filled.Explore, "استكشف") { onAction(DrawerAction.EXPLORE) } }
                item { DItem(Icons.Filled.VideoLibrary, "الفيديوهات") { onAction(DrawerAction.VIDEOS) } }
                item { DItem(Icons.Filled.Sensors, "البث المباشر") { onAction(DrawerAction.LIVE) } }
                item { DItem(Icons.Filled.Mail, "الرسائل") { onAction(DrawerAction.MESSAGES) } }
                item { DItem(Icons.Filled.Notifications, "الإشعارات", AppState.unreadNotifs) { onAction(DrawerAction.NOTIFICATIONS) } }
                item { DItem(Icons.Filled.Person, "الملف الشخصي") { onAction(DrawerAction.PROFILE) } }
                item { DItem(Icons.Filled.Movie, "صانع المحتوى") { onAction(DrawerAction.CREATOR) } }
                item { DItem(Icons.Filled.BarChart, "الإحصائيات") { onAction(DrawerAction.STATS) } }
                item { DItem(Icons.Filled.Bookmark, "المحفوظات") { onAction(DrawerAction.SAVED) } }
                item { DItem(Icons.Filled.AccountBalanceWallet, "الهدايا والمحفظة") { onAction(DrawerAction.WALLET) } }
                item { DItem(Icons.Filled.EmojiEvents, "الإنجازات") { onAction(DrawerAction.ACHIEVEMENTS) } }
                item { HorizontalDivider(Modifier.padding(vertical = 6.dp)) }
                item { DItem(Icons.Filled.Settings, "الإعدادات") { onAction(DrawerAction.SETTINGS) } }
                item { DItem(Icons.Filled.Lock, "الخصوصية") { onAction(DrawerAction.PRIVACY) } }
                item { DItem(Icons.Filled.Info, "حول VYRO") { onAction(DrawerAction.ABOUT) } }
            }
            HorizontalDivider()
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (txt, col) = when {
                        NetState.net == Net.OFFLINE -> "غير متصل" to Color(0xFFEF4444)
                        NetState.serverDown -> "الخادم غير متاح" to Color(0xFFF59E0B)
                        NetState.net == Net.WEAK -> "اتصال ضعيف" to Color(0xFFF59E0B)
                        else -> "متصل" to Color(0xFF22C55E)
                    }
                    Box(Modifier.size(9.dp).clip(CircleShape).background(col))
                    Spacer(Modifier.width(8.dp))
                    Text(txt, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("VYRO ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GhostButton("تسجيل الخروج", { onAction(DrawerAction.LOGOUT) }, Modifier.fillMaxWidth().height(44.dp))
            }
        }
    }
}
