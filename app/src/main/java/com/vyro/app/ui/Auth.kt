package com.vyro.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vyro.app.Api
import com.vyro.app.apiMessage
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun AuthScreen(onDone: () -> Unit) {
    var signup by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        if (email.isBlank() || pass.length < 6) { msg = "اكتب الإيميل وكلمة سر 6 حروف على الأقل"; return }
        if (signup) {
            val y = year.toIntOrNull()
            if (!Regex("^[a-z0-9_.]{3,24}$").matches(username.lowercase())) { msg = "اسم المستخدم 3-24 حرف إنجليزي أو أرقام أو _ ."; return }
            if (y == null || y < 1930 || y > thisYear) { msg = "اكتب سنة ميلاد صحيحة"; return }
            if (thisYear - y < 13) { msg = "لازم عمرك 13 سنة أو أكتر"; return }
        }
        busy = true; msg = null
        scope.launch {
            try {
                if (signup) {
                    val ok = Api.signUp(email.trim(), pass, username.trim().lowercase(), name.trim(), year.toInt())
                    if (ok) onDone() else { msg = "اتبعتلك إيميل تأكيد. أكده وبعدين سجّل دخول."; signup = false }
                } else { Api.signIn(email.trim(), pass); onDone() }
            } catch (e: Exception) { msg = apiMessage(e) }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        Arrangement.Center, Alignment.CenterHorizontally
    ) {
        Text("VYRO", fontSize = 44.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text(if (signup) "أنشئ حسابك" else "سجّل دخولك", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        if (signup) {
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
        msg?.let { Spacer(Modifier.height(10.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(18.dp))
        Button(onClick = { submit() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text(if (signup) "إنشاء حساب" else "دخول")
        }
        TextButton(onClick = { signup = !signup; msg = null }) { Text(if (signup) "عندي حساب" else "مفيش عندي حساب؟ سجّل") }
    }
}
