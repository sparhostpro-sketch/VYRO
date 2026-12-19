@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.vyro.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vyro.app.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private class WalletData(val w: Wallet, val packs: List<CoinPackage>, val reqs: List<TopupReq>, val ledger: List<LedgerRow>)

private fun kindAr(k: String) = when (k) {
    "topup" -> "شحن رصيد"; "gift_sent" -> "هدية مرسلة"; "gift_received" -> "هدية مستلمة"; "admin_adjust" -> "تعديل من الإدارة"; else -> k
}
private fun statusAr(s: String) = when (s) { "pending" -> "قيد المراجعة"; "approved" -> "تم الشحن"; else -> "مرفوض" }

@Composable
fun WalletScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<CoinPackage?>(null) }
    var created by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Text("المحفظة", style = MaterialTheme.typography.titleLarge)
        }
        Load(key = "wallet", block = {
            val me = Api.userId
            WalletData(
                Api.list<Wallet>("wallets?select=balance,earnings&user_id=eq.$me").firstOrNull() ?: Wallet(),
                Api.list("coin_packages?select=*&active=eq.true&order=coins.asc"),
                Api.list("topup_requests?select=*&user_id=eq.$me&order=id.desc&limit=10"),
                Api.list("ledger?select=*&user_id=eq.$me&order=id.desc&limit=30")
            )
        }) { d, reload ->
            LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("رصيد V-Coins", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${d.w.balance}", fontSize = 38.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                            Text("أرباح الهدايا: ${d.w.earnings}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item { Text("باقات الشحن", fontWeight = FontWeight.Bold) }
                items(d.packs, key = { "p${it.id}" }) { p ->
                    Card(onClick = { confirm = p }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${p.name} — ${p.coins} 🪙")
                            Text("${p.price_egp} ج.م", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (d.reqs.isNotEmpty()) item { Text("طلبات الشحن", fontWeight = FontWeight.Bold) }
                items(d.reqs, key = { "r${it.id}" }) { r ->
                    Column {
                        Text("${r.reference} — ${r.coins} عملة — ${statusAr(r.status)}")
                        Text(r.created_at.shortDate(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (d.ledger.isNotEmpty()) item { Text("السجل", fontWeight = FontWeight.Bold) }
                items(d.ledger, key = { "l${it.id}" }) { l ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(kindAr(l.kind))
                            Text(l.created_at.shortDate(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Text((if (l.amount > 0) "+" else "") + l.amount, color = if (l.amount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
            confirm?.let { p ->
                AlertDialog(
                    onDismissRequest = { confirm = null },
                    title = { Text("طلب شحن ${p.coins} عملة") },
                    text = { Text("هيتعمل طلب برقم مرجعي، وبعد الدفع الإدارة بتراجعه وتضيف الرصيد.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirm = null
                            scope.launch {
                                try {
                                    val r = Api.json.parseToJsonElement(Api.rpc("request_topup", buildJsonObject { put("p_package", p.id) })).jsonObject
                                    created = r["reference"]!!.jsonPrimitive.content
                                    reload()
                                } catch (e: Exception) { toast(ctx, apiMessage(e)) }
                            }
                        }) { Text("اطلب") }
                    },
                    dismissButton = { TextButton(onClick = { confirm = null }) { Text("إلغاء") } }
                )
            }
        }
    }
    created?.let { ref ->
        AlertDialog(
            onDismissRequest = { created = null },
            title = { Text("الرقم المرجعي: $ref") },
            text = { Text(AppState.topupInstructions.ifBlank { "تواصل مع الإدارة وابعتلهم الرقم المرجعي." }) },
            confirmButton = { TextButton(onClick = { created = null }) { Text("تمام") } }
        )
    }
}
