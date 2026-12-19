package com.vyro.app.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.vyro.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun Item(title: String, sub: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (sub != null) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun SettingsScreen(open: (Dest) -> Unit, back: () -> Unit, onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var deleteDialog by remember { mutableStateOf(false) }
    var confirmText by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("الإعدادات", style = MaterialTheme.typography.titleLarge)
        }
        Item("تعديل البروفايل والخصوصية", "الاسم، الصورة، الحساب الخاص، مين يراسلك") { open(Dest.EditProfile) }
        Item("المحفظة", "الرصيد وطلبات الشحن والسجل") { open(Dest.Wallet) }
        Item("الإشعارات") { open(Dest.Notifications) }
        Item("تصدير بياناتي", "ملف JSON فيه بياناتك") {
            scope.launch {
                try {
                    val data = Api.rpc("export_my_data")
                    val f = File(ctx.cacheDir, "vyro-data.json")
                    withContext(Dispatchers.IO) { f.writeText(data) }
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ctx.startActivity(Intent.createChooser(i, "حفظ البيانات"))
                } catch (e: Exception) { toast(ctx, apiMessage(e)) }
            }
        }
        Item("تسجيل الخروج") { scope.launch { Api.signOut(); onLogout() } }
        Item("حذف الحساب نهائيًا", "بيتمسح حسابك ومنشوراتك ورسايلك") { deleteDialog = true }
    }

    if (deleteDialog) AlertDialog(
        onDismissRequest = { deleteDialog = false },
        title = { Text("حذف الحساب") },
        text = {
            Column {
                Text("العملية دي مش بترجع. اكتب كلمة «حذف» للتأكيد.")
                OutlinedTextField(confirmText, { confirmText = it }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = confirmText.trim() == "حذف", onClick = {
                deleteDialog = false
                scope.launch {
                    try { Api.rpc("delete_my_account"); Api.clearSession(); onLogout() } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                }
            }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { deleteDialog = false }) { Text("إلغاء") } }
    )
}
