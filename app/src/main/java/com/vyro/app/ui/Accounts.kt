package com.vyro.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vyro.app.*
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts = SessionStore.accounts
    val activeId = SessionStore.activeId
    var manage by remember { mutableStateOf<Account?>(null) }
    var confirmAll by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("الحسابات", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text("${accounts.size} / ${SessionStore.MAX}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(accounts, key = { it.userId }) { a ->
                val active = a.userId == activeId
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(a.avatarUrl, a.displayName.ifBlank { a.username.ifBlank { "؟" } }, 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.displayName.ifBlank { a.username.ifBlank { "حساب" } }, fontWeight = FontWeight.Bold)
                            Text("@${a.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (active) Icon(Icons.Filled.CheckCircle, "الحساب النشط", tint = Color(0xFF22C55E))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!active) GradientButton("تبديل", { Api.switchTo(a.userId) }, Modifier.weight(1f))
                        else Text("الحساب النشط", Modifier.weight(1f), color = Color(0xFF22C55E))
                        GhostButton("إدارة", { manage = a }, Modifier.weight(1f))
                    }
                }
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton("إضافة حساب", {
                if (accounts.size >= SessionStore.MAX) toast(ctx, "وصلت للحد الأقصى: ${SessionStore.MAX} حسابات")
                else Api.addingAccount = true
            }, Modifier.fillMaxWidth())
            GhostButton("تسجيل الخروج من كل الحسابات", { confirmAll = true }, Modifier.fillMaxWidth())
        }
    }

    manage?.let { a ->
        AlertDialog(
            onDismissRequest = { manage = null },
            title = { Text(a.displayName.ifBlank { a.username }) },
            text = { Text("هيتشال الحساب ده من الجهاز بس وتتلغي جلسته هنا. حسابه وبياناته على السيرفر مبتتمسحش، وتقدر تسجّل دخول بيه تاني.") },
            confirmButton = {
                TextButton(onClick = { manage = null; scope.launch { Api.signOutAccount(a.userId) } }) {
                    Text("تسجيل الخروج وإزالة", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { manage = null }) { Text("إلغاء") } }
        )
    }
    if (confirmAll) AlertDialog(
        onDismissRequest = { confirmAll = false },
        title = { Text("تسجيل الخروج من كل الحسابات؟") },
        text = { Text("هتتلغي جلسات كل الحسابات على الجهاز ده.") },
        confirmButton = { TextButton(onClick = { confirmAll = false; scope.launch { Api.signOutAll() } }) { Text("خروج من الكل", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("إلغاء") } }
    )
}
