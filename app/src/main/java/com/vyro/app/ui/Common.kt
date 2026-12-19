package com.vyro.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vyro.app.ProfileLite
import com.vyro.app.apiMessage
import com.vyro.app.name
import kotlinx.coroutines.CancellationException

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

@Composable
fun Avatar(url: String?, name: String, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold)
    }
}

@Composable
fun NameWithBadge(p: ProfileLite?, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(p.name(), fontWeight = FontWeight.Bold, color = color)
        if (p?.verified == true) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.Verified, null, tint = VBlue, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable fun Spinner() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

@Composable
fun EmptyState(text: String) = Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun ErrorBox(msg: String, retry: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally
) {
    Text(msg, color = MaterialTheme.colorScheme.error)
    Spacer(Modifier.height(12.dp))
    Button(onClick = retry) { Text("إعادة المحاولة") }
}

/** يحمّل بيانات مرة واحدة، ويدّي دالة reload لإعادة التحميل. */
@Composable
fun <T> Load(key: Any? = Unit, block: suspend () -> T, content: @Composable (T, () -> Unit) -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var data by remember(key) { mutableStateOf<T?>(null) }
    var err by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, tick) {
        try { data = block(); err = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { err = apiMessage(e) }
    }
    val d = data
    val e = err
    when {
        d != null -> content(d) { tick++ }
        e != null -> ErrorBox(e) { tick++ }
        else -> Spinner()
    }
}

fun String.shortDate(): String = take(16).replace('T', ' ')
