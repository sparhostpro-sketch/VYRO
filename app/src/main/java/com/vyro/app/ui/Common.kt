package com.vyro.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.vyro.app.*
import kotlinx.coroutines.CancellationException

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

@Composable
fun VyroLogo(logoSize: Dp = 64.dp) {
    Canvas(Modifier.size(logoSize)) {
        val w = size.width
        drawRoundRect(brush = BrandBrush, cornerRadius = CornerRadius(w * 0.26f, w * 0.26f))
        val v = Path().apply {
            moveTo(w * .22f, w * .34f); lineTo(w * .38f, w * .34f); lineTo(w * .50f, w * .64f)
            lineTo(w * .62f, w * .34f); lineTo(w * .78f, w * .34f); lineTo(w * .57f, w * .80f)
            lineTo(w * .43f, w * .80f); close()
        }
        drawPath(v, Color.White)
        val crown = Path().apply {
            moveTo(w * .36f, w * .27f); lineTo(w * .40f, w * .13f); lineTo(w * .46f, w * .22f)
            lineTo(w * .50f, w * .10f); lineTo(w * .54f, w * .22f); lineTo(w * .60f, w * .13f)
            lineTo(w * .64f, w * .27f); close()
        }
        drawPath(crown, VGold)
    }
}

@Composable
fun VyroBackdrop(modifier: Modifier = Modifier.fillMaxSize(), content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.background(MaterialTheme.colorScheme.background).drawBehind {
            drawCircle(
                brush = Brush.radialGradient(listOf(VPurple.copy(alpha = 0.40f), Color.Transparent), center = Offset(size.width * 0.15f, size.height * 0.05f), radius = size.width),
                radius = size.width, center = Offset(size.width * 0.15f, size.height * 0.05f)
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(VNeon.copy(alpha = 0.25f), Color.Transparent), center = Offset(size.width * 0.95f, size.height * 0.95f), radius = size.width),
                radius = size.width, center = Offset(size.width * 0.95f, size.height * 0.95f)
            )
        },
        content = content
    )
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(1.dp, Brush.linearGradient(listOf(VPurple.copy(alpha = 0.6f), VNeon.copy(alpha = 0.2f))), shape)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun GradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "btn")
    Box(
        modifier.height(50.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(16.dp))
            .background(if (enabled) BrandBrush else SolidColor(Color(0xFF4B4566)))
            .clickable(interactionSource = src, indication = null, enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        else Text(text, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.height(50.dp).clip(shape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(1.dp, MaterialTheme.colorScheme.outline, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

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
fun NameWithBadge(p: ProfileLite?, color: Color = Color.Unspecified) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(p.name(), fontWeight = FontWeight.Bold, color = color)
        if (p?.verified == true) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.Verified, null, tint = VCyan, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
fun StateScreen(
    icon: ImageVector, title: String, subtitle: String = "", actionLabel: String? = null,
    onAction: () -> Unit = {}, modifier: Modifier = Modifier.fillMaxSize()
) {
    Column(modifier.padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(92.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)), Alignment.Center) {
            Icon(icon, null, Modifier.size(46.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (actionLabel != null) {
            Spacer(Modifier.height(18.dp))
            GradientButton(actionLabel, onAction, Modifier.width(210.dp))
        }
    }
}

@Composable
fun Spinner(label: String = "جاري تحميل المحتوى") = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(12.dp))
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun EmptyState(text: String, icon: ImageVector = Icons.Filled.Inbox) = StateScreen(icon, text)

@Composable
fun ErrorBox(msg: String, retry: () -> Unit) {
    when {
        NetState.net == Net.OFFLINE -> StateScreen(Icons.Filled.WifiOff, "مفيش اتصال بالإنترنت", "اتأكد من الشبكة وجرّب تاني", "إعادة المحاولة", retry)
        NetState.serverDown -> StateScreen(Icons.Filled.CloudOff, "الخادم مش متاح حاليًا", "جرّب بعد شوية", "إعادة المحاولة", retry)
        else -> StateScreen(Icons.Filled.ErrorOutline, "حصلت مشكلة", msg, "إعادة المحاولة", retry)
    }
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
    val net = NetState.net
    LaunchedEffect(net) { if (net == Net.ONLINE && err != null) tick++ }
    val d = data
    val e = err
    when {
        d != null -> content(d) { tick++ }
        e != null -> ErrorBox(e) { tick++ }
        else -> Spinner()
    }
}

/** شريط حالة الشبكة والخادم، مش مزعج. */
@Composable
fun NetBanner() {
    val net = NetState.net
    val down = NetState.serverDown
    val show = net != Net.ONLINE || down
    AnimatedVisibility(visible = show) {
        val (txt, col, ic) = when {
            net == Net.OFFLINE -> Triple("مفيش اتصال بالإنترنت. اللي هتنشره هيتحفظ ويترفع لما يرجع", MaterialTheme.colorScheme.error, Icons.Filled.WifiOff)
            down -> Triple("الخادم مش متاح حاليًا، بنحاول تاني", Color(0xFFB45309), Icons.Filled.CloudOff)
            else -> Triple("الإنترنت ضعيف، التحميل ممكن يتأخر", Color(0xFFB45309), Icons.Filled.NetworkCheck)
        }
        Row(Modifier.fillMaxWidth().background(col).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ic, null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(txt, color = Color.White, style = MaterialTheme.typography.bodySmall)
        }
    }
}

fun String.shortDate(): String = take(16).replace('T', ' ')

fun formatTime(iso: String): String = try {
    val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    val d = f.parse(iso.take(19))!!
    val now = java.util.Calendar.getInstance()
    val c = java.util.Calendar.getInstance().apply { time = d }
    val same = now.get(java.util.Calendar.YEAR) == c.get(java.util.Calendar.YEAR) && now.get(java.util.Calendar.DAY_OF_YEAR) == c.get(java.util.Calendar.DAY_OF_YEAR)
    java.text.SimpleDateFormat(if (same) "HH:mm" else "d/M", java.util.Locale.getDefault()).format(d)
} catch (e: Exception) { iso.take(10) }

@Composable
fun AvatarWithStatus(url: String?, name: String, size: Dp, online: Boolean) {
    Box {
        Avatar(url, name, size)
        if (online) Box(
            Modifier.align(Alignment.BottomEnd).size(size / 4).clip(CircleShape).background(Color(0xFF22C55E))
                .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
        )
    }
}
