package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.TrackedOrderEntity
import com.example.domain.PnlCalculator
import com.example.ui.TronViewModel
import com.example.ui.components.BiasBadge
import com.example.ui.components.MetricCell
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.EmeraldContainer
import java.util.Locale

@Composable
fun OrdersScreen(
    viewModel: TronViewModel,
    onJumpToTerminal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val orders by viewModel.orders.collectAsStateWithLifecycle()

    var symbol by remember { mutableStateOf("XAUUSD") }
    var side by remember { mutableStateOf("BUY") }
    var lotsText by remember { mutableStateOf("0.10") }
    var entryText by remember { mutableStateOf("2645.50") }
    var currentExitText by remember { mutableStateOf("2658.00") }
    var slText by remember { mutableStateOf("2639.00") }
    var tpText by remember { mutableStateOf("2660.00") }
    var leverageText by remember { mutableStateOf("500") }
    var balanceText by remember { mutableStateOf("1000") }
    var strategyText by remember { mutableStateOf("") }

    var closingOrder by remember { mutableStateOf<TrackedOrderEntity?>(null) }
    var closePriceDraft by remember { mutableStateOf("") }

    val lots = lotsText.toDoubleOrNull() ?: 0.0
    val entry = entryText.toDoubleOrNull() ?: 0.0
    val exit = currentExitText.toDoubleOrNull() ?: entry
    val sl = slText.toDoubleOrNull()
    val tp = tpText.toDoubleOrNull()
    val leverage = leverageText.toIntOrNull() ?: 500
    val balance = balanceText.toDoubleOrNull() ?: 1000.0

    val pnlResult = PnlCalculator.calculatePnl(
        symbol = symbol,
        side = side,
        lots = lots,
        entryPrice = entry,
        currentOrExitPrice = exit,
        stopLoss = sl,
        takeProfit = tp,
        leverage = leverage,
        accountBalance = balance,
    )

    val realizedCurve = remember(orders) {
        val closed = orders.filter { it.status != "OPEN" }.sortedBy { it.closedAt ?: it.openedAt }
        var running = 0.0
        listOf(0.0) + closed.map {
            running += it.realizedPnl
            running
        }
    }
    val totalRealized = realizedCurve.lastOrNull() ?: 0.0
    val openCount = orders.count { it.status == "OPEN" }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Orders & P&L", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "$openCount active • Realized ${PnlCalculator.formatMoney(totalRealized)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (totalRealized >= 0.0) EmeraldBull else CrimsonBear,
                    )
                }
                OutlinedButton(
                    onClick = onJumpToTerminal,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Open Exness")
                }
            }
        }

        // Disclaimer banner
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.order_log_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Realized P&L Curve Card
        if (realizedCurve.size > 1) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("REALIZED P&L CURVE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                PnlCalculator.formatMoney(totalRealized),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (totalRealized >= 0.0) EmeraldBull else CrimsonBear,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        EquityCurveChart(
                            values = realizedCurve,
                            lineColor = if (totalRealized >= 0.0) EmeraldBull else CrimsonBear,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                        )
                    }
                }
            }
        }

        // P&L Calculator & Target Setter
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("P&L Calculator & Target Setter", style = MaterialTheme.typography.titleMedium)

                    // Instrument quick chips
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PnlCalculator.supportedInstruments.forEach { spec ->
                            val selected = symbol == spec.symbol
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) CyanPulse else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier.clickable {
                                    symbol = spec.symbol
                                    entryText = PnlCalculator.formatPrice(spec.symbol, spec.defaultPrice)
                                    val delta = spec.pipSize * 100.0
                                    currentExitText = PnlCalculator.formatPrice(
                                        spec.symbol,
                                        if (side == "BUY") spec.defaultPrice + delta else spec.defaultPrice - delta,
                                    )
                                    slText = PnlCalculator.formatPrice(
                                        spec.symbol,
                                        if (side == "BUY") spec.defaultPrice - delta * 0.5 else spec.defaultPrice + delta * 0.5,
                                    )
                                    tpText = PnlCalculator.formatPrice(
                                        spec.symbol,
                                        if (side == "BUY") spec.defaultPrice + delta else spec.defaultPrice - delta,
                                    )
                                },
                            ) {
                                Text(
                                    text = spec.symbol,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    // BUY / SELL segmented buttons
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
                                .testTag("order_side_buy"),
                        ) { Text("BUY / LONG", fontWeight = FontWeight.Bold) }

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
                                .testTag("order_side_sell"),
                        ) { Text("SELL / SHORT", fontWeight = FontWeight.Bold) }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Entry", entryText, { entryText = it }, Modifier.weight(1f))
                        NumberField("Current / Target", currentExitText, { currentExitText = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Stop Loss", slText, { slText = it }, Modifier.weight(1f))
                        NumberField("Take Profit", tpText, { tpText = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Lots", lotsText, { lotsText = it }, Modifier.weight(1f))
                        NumberField("Leverage", leverageText, { leverageText = it }, Modifier.weight(1f))
                        NumberField("Balance $", balanceText, { balanceText = it }, Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = strategyText,
                        onValueChange = { strategyText = it },
                        label = { Text("Strategy tag (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Live Calculation Readout
                    val netColor = if (pnlResult.netPnl >= 0.0) EmeraldBull else CrimsonBear
                    Surface(
                        color = if (pnlResult.netPnl >= 0.0) EmeraldContainer.copy(alpha = 0.55f) else CrimsonContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, netColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("ESTIMATED P&L", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = PnlCalculator.formatMoney(pnlResult.netPnl),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = netColor,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = String.format(Locale.US, "%+.1f pips", pnlResult.pipsMoved),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = netColor,
                                )
                                Text(
                                    text = "Margin: $${String.format(Locale.US, "%,.2f", pnlResult.estimatedMargin)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricCell(
                            label = "Risk to SL",
                            value = pnlResult.potentialRisk?.let { "-$${String.format(Locale.US, "%.2f", it)}" } ?: "—",
                            valueColor = CrimsonBear,
                            modifier = Modifier.weight(1f),
                        )
                        MetricCell(
                            label = "Reward to TP",
                            value = pnlResult.potentialReward?.let { "+$${String.format(Locale.US, "%.2f", it)}" } ?: "—",
                            valueColor = EmeraldBull,
                            modifier = Modifier.weight(1f),
                        )
                        MetricCell(
                            label = "R:R / Risk %",
                            value = buildString {
                                append(pnlResult.riskRewardRatio?.let { String.format(Locale.US, "1:%.2f", it) } ?: "—")
                                pnlResult.riskPercentOfBalance?.let { append(String.format(Locale.US, " (%.1f%%)", it)) }
                            },
                            valueColor = AmberTarget,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Button(
                        onClick = {
                            if (entry > 0.0 && lots > 0.0) {
                                viewModel.placeTrackedOrder(
                                    symbol = symbol,
                                    side = side,
                                    lots = lots,
                                    entryPrice = entry,
                                    stopLoss = sl,
                                    takeProfit = tp,
                                    strategy = strategyText,
                                    notes = "Logged with target TP=${tpText.ifBlank { "—" }}",
                                )
                            }
                        },
                        enabled = entry > 0.0 && lots > 0.0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = Color(0xFF001F26),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("track_order_button"),
                    ) {
                        Icon(Icons.Default.AddTask, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Track Order & Set Target")
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.readyLiveOrder(side, lots, sl, tp)
                                onJumpToTerminal()
                            },
                            enabled = lots > 0.0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("orders_ready_live_button"),
                        ) {
                            Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ready Live")
                        }
                        Button(
                            onClick = {
                                viewModel.requestPlaceLiveOrder(side, lots, sl, tp, strategyText)
                                onJumpToTerminal()
                            },
                            enabled = lots > 0.0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (side == "BUY") EmeraldBull else CrimsonBear,
                                contentColor = if (side == "BUY") Color(0xFF002410) else Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("orders_place_live_button"),
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Place on Exness", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Order Ledger
        item {
            Text("Tracked Positions", style = MaterialTheme.typography.titleLarge)
        }

        if (orders.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No orders tracked yet. Use the calculator above to log an entry, set SL/TP targets, calculate live P&L, and stop positions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(orders, key = { it.id }) { order ->
                TrackedOrderCard(
                    order = order,
                    onCloseExnessClick = {
                        viewModel.requestCloseLiveOrder(
                            symbolFilter = order.symbol,
                            closeAll = false,
                            matchingLocalOrder = order,
                        )
                        onJumpToTerminal()
                    },
                    onStopClick = {
                        closePriceDraft = PnlCalculator.formatPrice(order.symbol, order.currentPrice)
                        closingOrder = order
                    },
                    onDeleteClick = { viewModel.deleteOrder(order.id) },
                )
            }
        }
    }

    closingOrder?.let { target ->
        val previewExit = closePriceDraft.toDoubleOrNull() ?: target.currentPrice
        val previewCalc = PnlCalculator.calculatePnl(
            symbol = target.symbol,
            side = target.side,
            lots = target.lots,
            entryPrice = target.entryPrice,
            currentOrExitPrice = previewExit,
        )
        AlertDialog(
            onDismissRequest = { closingOrder = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Stop / Close ${target.symbol} ${target.side}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter exit price to stop this tracked order and lock realized P&L:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = closePriceDraft,
                        onValueChange = { closePriceDraft = it },
                        label = { Text("Exit Price") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Text(
                        text = "Realized P&L: ${PnlCalculator.formatMoney(previewCalc.netPnl)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (previewCalc.netPnl >= 0.0) EmeraldBull else CrimsonBear,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.stopAndCloseOrder(target, previewExit, "STOPPED")
                        closingOrder = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonBear, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_stop_order_button"),
                ) { Text("Stop Position") }
            },
            dismissButton = {
                OutlinedButton(onClick = { closingOrder = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        textStyle = MaterialTheme.typography.labelMedium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    )
}

@Composable
private fun TrackedOrderCard(
    order: TrackedOrderEntity,
    onCloseExnessClick: () -> Unit,
    onStopClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val isOpen = order.status == "OPEN"
    val pnl = if (isOpen) {
        PnlCalculator.calculatePnl(order.symbol, order.side, order.lots, order.entryPrice, order.currentPrice).netPnl
    } else {
        order.realizedPnl
    }
    val pnlColor = if (pnl >= 0.0) EmeraldBull else CrimsonBear

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isOpen) CyanPulse.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(order.symbol, style = MaterialTheme.typography.titleMedium)
                    BiasBadge(bias = order.side)
                }
                Text(
                    text = PnlCalculator.formatMoney(pnl),
                    style = MaterialTheme.typography.titleMedium,
                    color = pnlColor,
                )
            }
            Text(
                text = "${order.lots} lots @ ${PnlCalculator.formatPrice(order.symbol, order.entryPrice)} → ${PnlCalculator.formatPrice(order.symbol, order.currentPrice)} • ${order.status}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (order.stopLoss != null || order.takeProfit != null) {
                Text(
                    text = "SL: ${order.stopLoss?.let { PnlCalculator.formatPrice(order.symbol, it) } ?: "—"}  |  TP: ${order.takeProfit?.let { PnlCalculator.formatPrice(order.symbol, it) } ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberTarget,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isOpen) {
                    OutlinedButton(
                        onClick = onCloseExnessClick,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = AmberTarget, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Close Live", color = AmberTarget, maxLines = 1)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = onStopClick,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonBear, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Default.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stop", maxLines = 1)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete order log", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun EquityCurveChart(
    values: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val minVal = values.minOrNull() ?: 0.0
        val maxVal = values.maxOrNull() ?: 1.0
        val range = (maxVal - minVal).takeIf { it > 0.0 } ?: 1.0

        val zeroY = size.height - (((0.0 - minVal) / range).toFloat() * size.height)
        if (zeroY in 0f..size.height) {
            drawLine(
                color = gridColor,
                start = Offset(0f, zeroY),
                end = Offset(size.width, zeroY),
                strokeWidth = 2f,
            )
        }

        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - (((v - minVal) / range).toFloat() * (size.height - 12f)) - 6f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = lineColor, radius = 5f, center = Offset(x, y))
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 4f, cap = StrokeCap.Round),
        )
    }
}
