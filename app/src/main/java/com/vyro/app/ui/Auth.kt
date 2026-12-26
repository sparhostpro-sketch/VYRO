package com.vyro.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vyro.app.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Calendar

@Composable
fun AuthScreen(onCancel: (() -> Unit)? = null, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) } // 0 دخول، 1 تسجيل، 2 هاتف
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var recoverDialog by remember { mutableStateOf(false) }

    fun thisYear() = Calendar.getInstance().get(Calendar.YEAR)

    fun submitEmail() {
        if (email.isBlank() || pass.length < 6) { msg = "اكتب الإيميل وكلمة سر 6 حروف على الأقل"; return }
        if (mode == 1) {
            val y = year.toIntOrNull()
            if (!Regex("^[a-z0-9_.]{3,24}$").matches(username.lowercase())) { msg = "اسم المستخدم 3-24 حرف إنجليزي أو أرقام أو _ ."; return }
            if (y == null || y < 1930 || y > thisYear()) { msg = "اكتب سنة ميلاد صحيحة"; return }
            if (thisYear() - y < 13) { msg = "لازم عمرك 13 سنة أو أكتر"; return }
        }
        busy = true; msg = null
        scope.launch {
            try {
                if (mode == 1) {
                    val ok = Api.signUp(email.trim(), pass, username.trim().lowercase(), name.trim(), year.toInt())
                    if (ok) onDone() else { msg = "اتبعتلك إيميل تأكيد. أكده وبعدين سجّل دخول."; mode = 0 }
                } else { Api.signIn(email.trim(), pass); onDone() }
            } catch (e: Exception) { msg = apiMessage(e) }
            busy = false
        }
    }

    fun social(provider: String) {
        msg = null; AppState.authError = null
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Api.oauthUrl(provider)))) }
        catch (e: Exception) { msg = "مفيش متصفح يفتح الرابط" }
    }

    VyroBackdrop {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            Arrangement.Center, Alignment.CenterHorizontally
        ) {
            if (onCancel != null) Row(Modifier.fillMaxWidth()) { TextButton(onClick = onCancel) { Text("رجوع") } }
            VyroLogo(84.dp)
            Spacer(Modifier.height(8.dp))
            Text("VYRO", fontSize = 40.sp, fontWeight = FontWeight.Black)
            Text("تواصل .. شارك .. استمتع", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))

            if (Api.sessionExpired) Banner("انتهت جلسة الدخول، سجّل دخول تاني")
            AppState.authError?.let { Banner(it) }

            GlassCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("دخول", "حساب جديد", "الهاتف").forEachIndexed { i, t ->
                        FilterChip(selected = mode == i, onClick = { mode = i; msg = null }, label = { Text(t) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (mode == 2) {
                    OutlinedTextField(phone, { phone = it }, label = { Text("رقم الهاتف بالكود (+20…)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    if (codeSent) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(code, { code = it.filter(Char::isDigit).take(8) }, label = { Text("كود التأكيد") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    }
                    msg?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.height(14.dp))
                    GradientButton(if (codeSent) "تأكيد الكود" else "ابعتلي الكود", {
                        busy = true; msg = null
                        scope.launch {
                            try {
                                if (!codeSent) { Api.phoneSendOtp(phone.trim()); codeSent = true }
                                else { Api.phoneVerify(phone.trim(), code.trim()); onDone() }
                            } catch (e: Exception) { msg = apiMessage(e) }
                            busy = false
                        }
                    }, Modifier.fillMaxWidth(), loading = busy)
                } else {
                    if (mode == 1) {
                        OutlinedTextField(name, { name = it }, label = { Text("الاسم") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(username, { username = it }, label = { Text("اسم المستخدم (إنجليزي)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("سنة الميلاد") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedTextField(email, { email = it }, label = { Text("الإيميل") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(pass, { pass = it }, label = { Text("كلمة السر") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    msg?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.height(14.dp))
                    GradientButton(if (mode == 1) "إنشاء حساب" else "دخول", { submitEmail() }, Modifier.fillMaxWidth(), loading = busy)
                    if (mode == 0) TextButton(onClick = { recoverDialog = true }) { Text("نسيت كلمة السر؟") }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("أو كمّل بـ", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Google", { social("google") }, Modifier.weight(1f))
                GhostButton("Facebook", { social("facebook") }, Modifier.weight(1f))
                GhostButton("Apple", { social("apple") }, Modifier.weight(1f))
            }
        }
    }

    if (recoverDialog) {
        var rEmail by remember { mutableStateOf(email) }
        AlertDialog(
            onDismissRequest = { recoverDialog = false },
            title = { Text("استعادة كلمة السر") },
            text = { OutlinedTextField(rEmail, { rEmail = it }, label = { Text("الإيميل") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    recoverDialog = false
                    scope.launch {
                        try { Api.recover(rEmail.trim()); toast(ctx, "لو الإيميل مسجّل هيوصلك رابط الاستعادة") }
                        catch (e: Exception) { toast(ctx, apiMessage(e)) }
                    }
                }) { Text("ابعت") }
            },
            dismissButton = { TextButton(onClick = { recoverDialog = false }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun Banner(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Warning, null, tint = VGold)
        Spacer(Modifier.width(8.dp))
        Text(text, color = VGold)
    }
}

/** بعد الدخول الاجتماعي أو بالهاتف: لازم سنة الميلاد (مرة واحدة). */
@Composable
fun CompleteProfileScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var year by remember { mutableStateOf("") }
    var uname by remember { mutableStateOf(AppState.me?.username.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    VyroBackdrop {
        Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            VyroLogo(72.dp)
            Spacer(Modifier.height(16.dp))
            Text("كمّل بياناتك", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                OutlinedTextField(uname, { uname = it.lowercase() }, label = { Text("اسم المستخدم") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("سنة الميلاد") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                GradientButton("حفظ", {
                    val y = year.toIntOrNull()
                    val now = Calendar.getInstance().get(Calendar.YEAR)
                    if (y == null || y < 1930 || y > now) { toast(ctx, "اكتب سنة ميلاد صحيحة"); return@GradientButton }
                    if (now - y < 13) { toast(ctx, "لازم عمرك 13 سنة أو أكتر"); return@GradientButton }
                    if (!Regex("^[a-z0-9_.]{3,24}$").matches(uname)) { toast(ctx, "اسم المستخدم غير صالح"); return@GradientButton }
                    busy = true
                    scope.launch {
                        try {
                            Api.rpc("set_birth_year", buildJsonObject { put("p_year", y) })
                            if (uname != AppState.me?.username) Api.patch("profiles?id=eq.${Api.userId}", buildJsonObject { put("username", uname) })
                            AppState.loadMe(); onDone()
                        } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                        busy = false
                    }
                }, Modifier.fillMaxWidth(), loading = busy)
            }
        }
    }
}
