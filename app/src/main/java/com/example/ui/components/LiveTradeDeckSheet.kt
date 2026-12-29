package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ai.TradeAnalysisResult
import com.example.browser.LiveTerminalSnapshot
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.EmeraldContainer

@Composable
fun LiveTradeDeckSheetContent(
    liveSnapshot: LiveTerminalSnapshot,
    lastAnalysis: TradeAnalysisResult?,
    isExecuting: Boolean,
    instantArmed: Boolean,
    maxLotCap: Double,
    onRefreshLive: () -> Unit,
    onToggleArmed: (Boolean) -> Unit,
    onReady: (side: String, lots: Double, sl: Double?, tp: Double?) -> Unit,
    onPlace: (side: String, lots: Double, sl: Double?, tp: Double?, strategy: String) -> Unit,
    onCloseOne: (symbolFilter: String?) -> Unit,
    onCloseAll: () -> Unit,
) {
    var side by remember {
        mutableStateOf(
            if (lastAnalysis?.marketBias.equals("BEARISH", ignoreCase = true)) "SELL" else "BUY",
        )
    }
    var lotsText by remember { mutableStateOf("0.01") }
    var slText by remember { mutableStateOf("") }
    var tpText by remember { mutableStateOf("") }
    var maxCapText by remember(maxLotCap) { mutableStateOf(maxLotCap.toString()) }

    val lots = lotsText.toDoubleOrNull() ?: 0.0
    val sl = slText.toDoubleOrNull()
    val tp = tpText.toDoubleOrNull()

    val isDemo = liveSnapshot.accountMode.equals("Demo", ignoreCase = true)
    val isReal = liveSnapshot.accountMode.equals("Real", ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header + Refresh live Exness DOM
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Live Order Execution Deck", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Reads, readies, places & closes orders directly in Exness.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRefreshLive,
                modifier = Modifier.testTag("trade_deck_refresh_button"),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Read live Exness terminal", tint = CyanPulse)
            }
        }

        // Live Terminal Readout Strip
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
                1.dp,
                when {
                    isReal -> CrimsonBear.copy(alpha = 0.55f)
                    isDemo -> EmeraldBull.copy(alpha = 0.45f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = liveSnapshot.symbol.ifBlank { "No pair detected" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        color = when {
                            isReal -> CrimsonContainer
                            isDemo -> EmeraldContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = liveSnapshot.accountMode.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = when {
                                isReal -> CrimsonBear
                                isDemo -> EmeraldBull
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Sell: ${liveSnapshot.sellPrice ?: "—"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CrimsonBear,
                    )
                    Text(
                        text = "Buy: ${liveSnapshot.buyPrice ?: "—"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse,
                    )
                    Text(
                        text = liveSnapshot.balanceText.ifBlank { "Balance —" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Ticket: ${if (liveSnapshot.isOrderPanelOpen) "OPEN" else "READY TO OPEN"} • Close btns visible: ${liveSnapshot.closeButtonCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberTarget,
                )
            }
        }

        // Prefill from AI button
        if (lastAnalysis != null) {
            OutlinedButton(
                onClick = {
                    side = if (lastAnalysis.marketBias.equals("BEARISH", ignoreCase = true)) "SELL" else "BUY"
                    extractFirstPrice(lastAnalysis.stopLoss)?.let { slText = it }
                    extractFirstPrice(lastAnalysis.takeProfit)?.let { tpText = it }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("trade_deck_prefill_ai_button"),
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Prefill from AI (${lastAnalysis.symbolDetected} ${lastAnalysis.marketBias})")
            }
        }

        // BUY / SELL Toggle
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val isBuy = side == "BUY"
            Button(
                onClick = { side = "BUY" },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isBuy) EmeraldBull else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (isBuy) Color(0xFF002410) else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("trade_deck_buy_toggle"),
            ) { Text("BUY", fontWeight = FontWeight.Bold) }

            Button(
                onClick = { side = "SELL" },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (!isBuy) CrimsonBear else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (!isBuy) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("trade_deck_sell_toggle"),
            ) { Text("SELL", fontWeight = FontWeight.Bold) }
        }

        // Lots, SL, TP
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = lotsText,
                onValueChange = { lotsText = it },
                label = { Text("Lots") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("trade_deck_lots_input"),
            )
            OutlinedTextField(
                value = slText,
                onValueChange = { slText = it },
                label = { Text("SL (opt)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = tpText,
                onValueChange = { tpText = it },
                label = { Text("TP (opt)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f),
            )
        }

        // Armed Instant Execution Safety Bar
        Surface(
            color = if (instantArmed) AmberContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                1.dp,
                if (instantArmed) AmberTarget.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (instantArmed) Icons.Default.Bolt else Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (instantArmed) AmberTarget else CyanPulse,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = if (instantArmed) "Instant Mode ARMED" else "Protected Confirm Mode",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (instantArmed) AmberTarget else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Max cap: $maxCapText lots",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = instantArmed,
                    onCheckedChange = onToggleArmed,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF1A1100),
                        checkedTrackColor = AmberTarget,
                    ),
                    modifier = Modifier.testTag("instant_execution_switch"),
                )
            }
        }

        // Primary 2 actions: READY & PLACE ORDER
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onReady(side, lots, sl, tp) },
                enabled = !isExecuting && lots > 0.0,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("trade_deck_ready_button"),
            ) {
                if (isExecuting) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ready")
                }
            }
            Button(
                onClick = {
                    onPlace(
                        side,
                        lots,
                        sl,
                        tp,
                        lastAnalysis?.recommendedStrategy.orEmpty(),
                    )
                },
                enabled = !isExecuting && lots > 0.0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (side == "BUY") EmeraldBull else CrimsonBear,
                    contentColor = if (side == "BUY") Color(0xFF002410) else Color.White,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
                    .testTag("trade_deck_place_button"),
            ) {
                if (isExecuting) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Place $side", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Close Order & Close All buttons
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onCloseOne(liveSnapshot.symbol.ifBlank { null }) },
                enabled = !isExecuting,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("trade_deck_close_one_button"),
            ) {
                Icon(Icons.Default.Close, contentDescription = null, tint = AmberTarget, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Close Order", color = AmberTarget)
            }
            Button(
                onClick = onCloseAll,
                enabled = !isExecuting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonContainer,
                    contentColor = CrimsonBear,
                ),
                border = BorderStroke(1.dp, CrimsonBear.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("trade_deck_close_all_button"),
            ) {
                Text("Close All", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private val FIRST_PRICE_REGEX = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?")

private fun extractFirstPrice(raw: String): String? =
    FIRST_PRICE_REGEX.find(raw)?.value?.replace(",", "")
