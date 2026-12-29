package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import com.example.data.StrategyEntity
import com.example.data.TradeReportEntity
import com.example.ui.TronViewModel
import com.example.ui.components.BiasBadge
import com.example.ui.components.MetricCell
import com.example.ui.components.TronAvatarImage
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull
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
    var selectedSection by remember { mutableIntStateOf(0) }
    var inspectedReport by remember { mutableStateOf<TradeReportEntity?>(null) }

    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text("Reports & Strategies", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(12.dp))

        // Segmented toggle
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { selectedSection = 0 },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selectedSection == 0) CyanPulse else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (selectedSection == 0) Color(0xFF001F26) else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("reports_tab_button"),
            ) {
                Text("Attack Reports (${reports.size})", maxLines = 1)
            }
            Button(
                onClick = { selectedSection = 1 },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selectedSection == 1) EmeraldBull else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (selectedSection == 1) Color(0xFF002410) else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("strategies_tab_button"),
            ) {
                Text("Strategies (${strategies.size})", maxLines = 1)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (selectedSection == 0) {
            if (reports.isEmpty()) {
                EmptyLibraryState(
                    title = "No Attack Reports Saved",
                    tip = "Run an Exness screen scan in the Analyst tab, then tap Save Full Attack Report to archive the analysis, targets, and action log.",
                )
            } else {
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
                                .clickable { inspectedReport = report },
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
                                Text(
                                    text = report.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                )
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
                                        IconButton(
                                            onClick = { shareReportText(context, report) },
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = "Share report", tint = CyanPulse)
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteReport(report.id) },
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete report", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (strategies.isEmpty()) {
                EmptyLibraryState(
                    title = "No Saved Strategies",
                    tip = "Use the AI Strategy Researcher inside the Analyst tab to generate and save custom Exness playbooks.",
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    items(strategies, key = { it.id }) { strat ->
                        StrategyLibraryCard(
                            strategy = strat,
                            onDelete = { viewModel.deleteStrategy(strat.id) },
                        )
                    }
                }
            }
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
                IconButton(onClick = onDelete) {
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
