package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.StrategyDraft
import com.example.ai.SuggestedBrowserAction
import com.example.ai.TradeAnalysisResult
import com.example.ui.AnalysisUiState
import com.example.ui.StrategyUiState
import com.example.ui.TronViewModel
import com.example.ui.components.BiasBadge
import com.example.ui.components.MetricCell
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull

@Composable
fun AnalystScreen(
    viewModel: TronViewModel,
    onJumpToTerminal: () -> Unit,
    onJumpToReports: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val lastAnalysis by viewModel.lastAnalysis.collectAsStateWithLifecycle()
    val strategyState by viewModel.strategyState.collectAsStateWithLifecycle()

    var focusPrompt by remember { mutableStateOf("") }
    var strategySymbol by remember { mutableStateOf("XAUUSD") }
    var strategyTimeframe by remember { mutableStateOf("M15") }
    var strategyStyle by remember { mutableStateOf("SMC Breakout") }
    var strategyNotes by remember { mutableStateOf("") }

    val heroPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_terminal_hero_1798494053009)
    } else {
        null
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Hero card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)),
            ) {
                AsyncImage(
                    model = R.drawable.img_terminal_hero_1798494053009,
                    contentDescription = "Tron AI market analysis header",
                    placeholder = heroPainter,
                    error = heroPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 7f),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x66070B12),
                                    Color(0xEE070B12),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_badge),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = CyanPulse,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tron Vision Analyst",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Reads live Exness charts, predicts next move, finds entries, exits & clickable controls.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Scan trigger card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = focusPrompt,
                        onValueChange = { focusPrompt = it },
                        label = { Text("Optional analysis focus") },
                        placeholder = { Text("e.g., Find M15 Gold liquidity sweep entry & TP") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("analyst_focus_input"),
                    )
                    Button(
                        onClick = { viewModel.analyzeCurrentPage(focusPrompt) },
                        enabled = analysisState !is AnalysisUiState.Scanning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = Color(0xFF001F26),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("run_vision_analysis_button"),
                    ) {
                        if (analysisState is AnalysisUiState.Scanning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = Color(0xFF001F26),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Analyzing live Exness viewport...")
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scan Exness Screen Now")
                        }
                    }
                }
            }
        }

        // Error card
        if (analysisState is AnalysisUiState.Error) {
            val message = (analysisState as AnalysisUiState.Error).message
            item {
                Surface(
                    color = CrimsonContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonBear.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = CrimsonBear)
                        Column {
                            Text("Analysis Error", style = MaterialTheme.typography.titleSmall, color = CrimsonBear)
                            Text(message, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Latest Analysis Report
        val result = lastAnalysis
        if (result != null) {
            item {
                AnalysisReportCard(
                    result = result,
                    onReadyTrade = {
                        val side = if (result.marketBias.equals("BEARISH", ignoreCase = true)) "SELL" else "BUY"
                        val sl = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?").find(result.stopLoss)?.value?.replace(",", "")?.toDoubleOrNull()
                        val tp = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?").find(result.takeProfit)?.value?.replace(",", "")?.toDoubleOrNull()
                        viewModel.readyLiveOrder(side, 0.01, sl, tp)
                        onJumpToTerminal()
                    },
                    onPlaceTrade = {
                        val side = if (result.marketBias.equals("BEARISH", ignoreCase = true)) "SELL" else "BUY"
                        val sl = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?").find(result.stopLoss)?.value?.replace(",", "")?.toDoubleOrNull()
                        val tp = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?").find(result.takeProfit)?.value?.replace(",", "")?.toDoubleOrNull()
                        viewModel.requestPlaceLiveOrder(side, 0.01, sl, tp, result.recommendedStrategy)
                        onJumpToTerminal()
                    },
                    onSaveReport = {
                        viewModel.saveFullAttackReport(result)
                        onJumpToReports()
                    },
                    onActionClick = { action ->
                        viewModel.handleSuggestedAction(action)
                        if (action.type in listOf("SCROLL_DOWN", "SCROLL_UP", "ZOOM_IN", "ZOOM_OUT", "NAVIGATE")) {
                            onJumpToTerminal()
                        }
                    },
                )
            }
        } else if (analysisState is AnalysisUiState.Idle) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            tint = CyanPulse,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "No Chart Scan Yet",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Open Exness Web Terminal in the Terminal tab, load a pair, then tap Scan Exness Screen Now for full AI analysis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // AI Strategy Researcher section
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "AI Strategy Researcher",
                style = MaterialTheme.typography.titleLarge,
            )
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = strategySymbol,
                            onValueChange = { strategySymbol = it.uppercase() },
                            label = { Text("Symbol") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = strategyTimeframe,
                            onValueChange = { strategyTimeframe = it.uppercase() },
                            label = { Text("Timeframe") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(0.75f),
                        )
                    }

                    val styles = listOf("SMC Breakout", "Scalping", "Trend Pullback", "Mean Reversion", "Liquidity Sweep")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        styles.forEach { option ->
                            val selected = option == strategyStyle
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) CyanPulse else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier.clickable { strategyStyle = option },
                            ) {
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = strategyNotes,
                        onValueChange = { strategyNotes = it },
                        label = { Text("Strategy constraints (optional)") },
                        placeholder = { Text("e.g., London session only, max 1% risk") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            viewModel.researchStrategy(strategySymbol, strategyTimeframe, strategyStyle, strategyNotes)
                        },
                        enabled = strategyState !is StrategyUiState.Loading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldBull,
                            contentColor = Color(0xFF002410),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("search_strategy_button"),
                    ) {
                        if (strategyState is StrategyUiState.Loading) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = Color(0xFF002410), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Researching...")
                        } else {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Research Strategy")
                        }
                    }

                    when (val st = strategyState) {
                        is StrategyUiState.Error -> Text(
                            text = st.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonBear,
                        )
                        is StrategyUiState.Ready -> StrategyDraftCard(
                            draft = st.draft,
                            onSave = { viewModel.saveStrategyDraft(st.draft) },
                        )
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalysisReportCard(
    result: TradeAnalysisResult,
    onReadyTrade: () -> Unit,
    onPlaceTrade: () -> Unit,
    onSaveReport: () -> Unit,
    onActionClick: (SuggestedBrowserAction) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = result.symbolDetected,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = result.chartPattern,
                        style = MaterialTheme.typography.bodySmall,
                        color = CyanPulse,
                    )
                }
                BiasBadge(bias = result.marketBias, confidence = result.confidenceScore)
            }

            Text(
                text = result.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Entry / SL / TP / RR Ladder
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCell("Entry Zone", result.entryZone, CyanPulse, Modifier.weight(1f))
                MetricCell("R:R Ratio", result.riskRewardRatio, AmberTarget, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                MetricCell("Stop Loss", result.stopLoss, CrimsonBear, Modifier.weight(1f))
                MetricCell("Take Profit", result.takeProfit, EmeraldBull, Modifier.weight(1f))
            }

            // Predicted Next Move
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "PREDICTED NEXT MOVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = result.predictedNextMove,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (result.recommendedStrategy.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Strategy: ${result.recommendedStrategy}",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldBull,
                        )
                    }
                }
            }

            // Indicators read
            if (result.indicatorsRead.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("SIGNALS & OBSERVATIONS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    result.indicatorsRead.forEach { obs ->
                        Text("• $obs", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Suggested browser actions
            if (result.suggestedActions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "BOT BROWSER ACTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    result.suggestedActions.forEach { action ->
                        Surface(
                            color = if (action.isSensitive) AmberContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (action.isSensitive) AmberTarget.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onActionClick(action) },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (action.isSensitive) Icons.Default.Shield else Icons.Default.TouchApp,
                                    contentDescription = null,
                                    tint = if (action.isSensitive) AmberTarget else CyanPulse,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (action.isSensitive) AmberTarget else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${action.type}${if (action.elementIndex != null) " #${action.elementIndex}" else ""} — ${action.reason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Risk warnings
            if (result.riskWarnings.isNotEmpty()) {
                Surface(
                    color = CrimsonContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("RISK AUDIT", style = MaterialTheme.typography.labelSmall, color = CrimsonBear)
                        result.riskWarnings.forEach { warning ->
                            Text("• $warning", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Direct AI -> Exness Order Execution Buttons
            val isBearish = result.marketBias.equals("BEARISH", ignoreCase = true)
            val suggestedSide = if (isBearish) "SELL" else "BUY"
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onReadyTrade,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("analyst_ready_trade_button"),
                ) {
                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ready $suggestedSide")
                }
                Button(
                    onClick = onPlaceTrade,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isBearish) CrimsonBear else EmeraldBull,
                        contentColor = if (isBearish) Color.White else Color(0xFF002410),
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("analyst_place_trade_button"),
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Execute $suggestedSide")
                }
            }

            OutlinedButton(
                onClick = onSaveReport,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_attack_report_button"),
            ) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Full Attack Report")
            }
        }
    }
}

@Composable
private fun StrategyDraftCard(
    draft: StrategyDraft,
    onSave: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, EmeraldBull.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(draft.title, style = MaterialTheme.typography.titleMedium, color = EmeraldBull)
            Text(
                "${draft.symbol} • ${draft.timeframe} • ${draft.style}",
                style = MaterialTheme.typography.labelSmall,
                color = CyanPulse,
            )
            Text(draft.summary, style = MaterialTheme.typography.bodySmall)
            Text("Entry: ${draft.entryRules}", style = MaterialTheme.typography.bodySmall)
            Text("Exit: ${draft.exitRules}", style = MaterialTheme.typography.bodySmall)
            Text("Risk: ${draft.riskRules}", style = MaterialTheme.typography.bodySmall)
            Text("Indicators: ${draft.indicators}", style = MaterialTheme.typography.labelSmall, color = AmberTarget)
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_strategy_button"),
            ) {
                Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save to Strategy Library")
            }
        }
    }
}
