package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.ChatMessage
import com.example.data.ActionLogEntity
import com.example.data.StrategyEntity
import com.example.data.TrackedOrderEntity
import com.example.data.TradeReportEntity
import com.example.domain.PnlCalculator
import com.example.ui.TronViewModel
import com.example.ui.components.BiasBadge
import com.example.ui.components.MetricCell
import com.example.ui.components.TronAvatarImage
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.EmeraldContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    viewModel: TronViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val strategies by viewModel.strategies.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val actionLogs by viewModel.persistedActionLogs.collectAsStateWithLifecycle()

    var selectedSection by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var inspectedReport by remember { mutableStateOf<TradeReportEntity?>(null) }

    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text("History & Reports", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "All chats, trades, reports, strategies, and actions saved on device",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))

        // Scrollable full-history section tabs
        val tabs = listOf(
            "Reports (${reports.size})" to CyanPulse,
            "Chat Log (${chatMessages.size})" to EmeraldBull,
            "Trades (${orders.size})" to AmberTarget,
            "Activity (${actionLogs.size})" to CyanPulse,
            "Strategies (${strategies.size})" to EmeraldBull,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            tabs.forEachIndexed { index, (label, accent) ->
                val active = selectedSection == index
                Button(
                    onClick = { selectedSection = index },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) accent else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = if (active) Color(0xFF001A20) else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("history_tab_$index"),
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (selectedSection in listOf(1, 2, 3)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search history") },
                    placeholder = { Text("Search remembered history...") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("history_search_input"),
                )
                if (selectedSection == 1 || selectedSection == 3) {
                    IconButton(
                        onClick = {
                            if (selectedSection == 1) viewModel.clearAllChatHistory()
                            else viewModel.clearAllActionLogs()
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear this history log",
                            tint = CrimsonBear,
                        )
                    }
                }
            }
        }

        when (selectedSection) {
            0 -> ReportsSection(
                reports = reports,
                dateFormatter = dateFormatter,
                onInspect = { inspectedReport = it },
                onShare = { shareReportText(context, it) },
                onDelete = { viewModel.deleteReport(it) },
            )
            1 -> ConversationHistorySection(
                messages = chatMessages.filter {
                    searchQuery.isBlank() ||
                        it.text.contains(searchQuery, ignoreCase = true) ||
                        it.commandBadge?.contains(searchQuery, ignoreCase = true) == true
                }.reversed(),
                dateFormatter = dateFormatter,
            )
            2 -> TradeHistorySection(
                orders = orders.filter {
                    searchQuery.isBlank() ||
                        it.symbol.contains(searchQuery, ignoreCase = true) ||
                        it.side.contains(searchQuery, ignoreCase = true) ||
                        it.strategy.contains(searchQuery, ignoreCase = true)
                },
                dateFormatter = dateFormatter,
                onDelete = { viewModel.deleteOrder(it) },
            )
            3 -> ActivityHistorySection(
                logs = actionLogs.filter {
                    searchQuery.isBlank() ||
                        it.message.contains(searchQuery, ignoreCase = true) ||
                        it.category.contains(searchQuery, ignoreCase = true)
                },
                dateFormatter = dateFormatter,
            )
            else -> StrategiesSection(
                strategies = strategies,
                onDelete = { viewModel.deleteStrategy(it) },
            )
        }
    }

    inspectedReport?.let { report ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedReport = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 24.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${report.symbol} Full Attack Report", style = MaterialTheme.typography.titleLarge)
                            Text(report.pageUrl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        BiasBadge(report.bias, report.confidence)
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricCell("Entry", report.entryZone, CyanPulse, Modifier.weight(1f))
                        MetricCell("SL", report.stopLoss, CrimsonBear, Modifier.weight(1f))
                        MetricCell("TP", report.takeProfit, EmeraldBull, Modifier.weight(1f))
                    }
                }
                item {
                    Text("EXECUTIVE SUMMARY", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                    Text(report.summary, style = MaterialTheme.typography.bodyMedium)
                }
                item {
                    Text("PREDICTED NEXT MOVE", style = MaterialTheme.typography.labelSmall, color = AmberTarget)
                    Text(report.predictedNextMove, style = MaterialTheme.typography.bodyMedium)
                }
                if (report.strategyUsed.isNotBlank()) {
                    item {
                        Text("STRATEGY", style = MaterialTheme.typography.labelSmall, color = EmeraldBull)
                        Text(report.strategyUsed, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (report.indicatorsText.isNotBlank()) {
                    item {
                        Text("INDICATORS & OBSERVATIONS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(report.indicatorsText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (report.riskWarningsText.isNotBlank()) {
                    item {
                        Text("RISK AUDIT", style = MaterialTheme.typography.labelSmall, color = CrimsonBear)
                        Text(report.riskWarningsText, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (report.actionLogText.isNotBlank()) {
                    item {
                        Text("ACTION LOG", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(report.actionLogText, style = MaterialTheme.typography.labelSmall)
                    }
                }
                item {
                    Button(
                        onClick = { shareReportText(context, report) },
                        colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = Color(0xFF001F26)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Share Report")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsSection(
    reports: List<TradeReportEntity>,
    dateFormatter: SimpleDateFormat,
    onInspect: (TradeReportEntity) -> Unit,
    onShare: (TradeReportEntity) -> Unit,
    onDelete: (Long) -> Unit,
) {
    if (reports.isEmpty()) {
        EmptyLibraryState(
            title = "No Attack Reports Saved",
            tip = "Run an Exness screen scan in the Analyst tab, then tap Save Full Attack Report to archive the analysis, targets, and action log.",
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(reports, key = { it.id }) { report ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onInspect(report) },
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(report.symbol, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "${report.chartPattern} • ${dateFormatter.format(Date(report.createdAt))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        BiasBadge(report.bias, report.confidence)
                    }
                    Text(report.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Entry: ${report.entryZone} • R:R ${report.riskRewardRatio}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                        )
                        Row {
                            IconButton(onClick = { onShare(report) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Share, contentDescription = "Share report", tint = CyanPulse)
                            }
                            IconButton(onClick = { onDelete(report.id) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete report", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationHistorySection(
    messages: List<ChatMessage>,
    dateFormatter: SimpleDateFormat,
) {
    if (messages.isEmpty()) {
        EmptyLibraryState(
            title = "No Conversations Yet",
            tip = "Every text and voice exchange with Tron AI (David) is permanently saved here.",
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(messages, key = { it.id }) { msg ->
            Surface(
                color = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (msg.isUser) CyanPulse.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (msg.isUser) "BOSS" else "TRON (DAVID)",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (msg.isUser) CyanPulse else EmeraldBull,
                            )
                            if (msg.isFromVoice) {
                                Icon(Icons.Default.Mic, contentDescription = "Voice", tint = CyanPulse, modifier = Modifier.size(13.dp))
                            }
                            msg.commandBadge?.let { badge ->
                                Surface(color = EmeraldContainer, shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldBull,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = dateFormatter.format(Date(msg.timestamp)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(msg.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun TradeHistorySection(
    orders: List<TrackedOrderEntity>,
    dateFormatter: SimpleDateFormat,
    onDelete: (Long) -> Unit,
) {
    if (orders.isEmpty()) {
        EmptyLibraryState(
            title = "No Trades Recorded Yet",
            tip = "Every BUY, SELL, and closed position placed through Tron AI stays archived here forever.",
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(orders, key = { it.id }) { order ->
            val pnlColor = if (order.realizedPnl >= 0.0) EmeraldBull else CrimsonBear
            val statusBg = when (order.status) {
                "OPEN" -> CyanContainer
                "CLOSED" -> EmeraldContainer
                else -> AmberContainer
            }
            val statusFg = when (order.status) {
                "OPEN" -> CyanPulse
                "CLOSED" -> EmeraldBull
                else -> AmberTarget
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = order.status,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = statusFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Text("${order.side} ${order.lots} ${order.symbol}", style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = PnlCalculator.formatMoney(order.realizedPnl),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = pnlColor,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Entry ${order.entryPrice} • SL ${order.stopLoss ?: "—"} • TP ${order.takeProfit ?: "—"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${order.strategy.ifBlank { "Tron Trade" }} • ${dateFormatter.format(Date(order.openedAt))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPulse,
                            )
                        }
                        IconButton(onClick = { onDelete(order.id) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete trade record", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityHistorySection(
    logs: List<ActionLogEntity>,
    dateFormatter: SimpleDateFormat,
) {
    if (logs.isEmpty()) {
        EmptyLibraryState(
            title = "No Activity Logged Yet",
            tip = "Every click, order execution, voice greeting, AI scan, and auto-fetched media drop is recorded here.",
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(logs, key = { it.id }) { log ->
            val (bg, fg) = when (log.category.uppercase(Locale.US)) {
                "TRADE" -> EmeraldContainer to EmeraldBull
                "VOICE" -> CyanContainer to CyanPulse
                "MEDIA" -> AmberContainer to AmberTarget
                "AI" -> CrimsonContainer to AmberTarget
                else -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = log.category,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = fg,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(log.message, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = dateFormatter.format(Date(log.createdAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StrategiesSection(
    strategies: List<StrategyEntity>,
    onDelete: (Long) -> Unit,
) {
    if (strategies.isEmpty()) {
        EmptyLibraryState(
            title = "No Saved Strategies",
            tip = "Use the AI Strategy Researcher inside the Analyst tab to generate and save custom Exness playbooks.",
        )
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
    ) {
        items(strategies, key = { it.id }) { strat ->
            StrategyLibraryCard(strategy = strat, onDelete = { onDelete(strat.id) })
        }
    }
}

@Composable
private fun StrategyLibraryCard(
    strategy: StrategyEntity,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, EmeraldBull.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strategy.title, style = MaterialTheme.typography.titleMedium, color = EmeraldBull)
                    Text(
                        "${strategy.symbol} • ${strategy.timeframe} • ${strategy.style}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse,
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete strategy", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(strategy.summary, style = MaterialTheme.typography.bodySmall)
            Text("Entry: ${strategy.entryRules}", style = MaterialTheme.typography.bodySmall)
            Text("Exit: ${strategy.exitRules}", style = MaterialTheme.typography.bodySmall)
            Text("Risk: ${strategy.riskRules}", style = MaterialTheme.typography.bodySmall)
            Text("Indicators: ${strategy.indicators}", style = MaterialTheme.typography.labelSmall, color = AmberTarget)
        }
    }
}

@Composable
private fun EmptyLibraryState(
    title: String,
    tip: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TronAvatarImage(size = 56.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = tip,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun shareReportText(context: android.content.Context, report: TradeReportEntity) {
    val body = buildString {
        appendLine("TRON AI — FULL ATTACK REPORT")
        appendLine("Symbol: ${report.symbol} | Bias: ${report.bias} (${report.confidence}%)")
        appendLine("Pattern: ${report.chartPattern}")
        appendLine("Entry: ${report.entryZone} | SL: ${report.stopLoss} | TP: ${report.takeProfit} | R:R: ${report.riskRewardRatio}")
        appendLine()
        appendLine("Summary: ${report.summary}")
        appendLine("Predicted Next Move: ${report.predictedNextMove}")
        if (report.strategyUsed.isNotBlank()) appendLine("Strategy: ${report.strategyUsed}")
        if (report.indicatorsText.isNotBlank()) appendLine("\nSignals:\n${report.indicatorsText}")
        if (report.riskWarningsText.isNotBlank()) appendLine("\nRisk Audit:\n${report.riskWarningsText}")
        appendLine("\nSource: ${report.pageUrl}")
    }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Tron AI Report: ${report.symbol} ${report.bias}")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(sendIntent, "Share Tron AI Report"))
}
