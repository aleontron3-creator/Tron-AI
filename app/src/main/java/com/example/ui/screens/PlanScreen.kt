package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.TradingPlanPreset
import com.example.ui.TronViewModel
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.EmeraldContainer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(
    viewModel: TronViewModel,
    modifier: Modifier = Modifier,
) {
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val maxLotCap by viewModel.maxLotCap.collectAsStateWithLifecycle()
    val liveTerminal by viewModel.webController.liveTerminal.collectAsStateWithLifecycle()
    val actionLog by viewModel.actionLog.collectAsStateWithLifecycle()

    var showBossOutDialog by remember { mutableStateOf(false) }
    var showStopClockPicker by remember { mutableStateOf(false) }
    var customHoursText by remember(session.customHours) { mutableStateOf(session.customHours.toString()) }
    var customMinutesText by remember(session.customMinutes) { mutableStateOf(session.customMinutes.toString()) }
    var bossLotText by remember(session.bossOutLotSize) { mutableStateOf(String.format(Locale.US, "%.2f", session.bossOutLotSize)) }
    var maxCapText by remember(maxLotCap) { mutableStateOf(String.format(Locale.US, "%.2f", maxLotCap)) }

    val timeFormat = remember { SimpleDateFormat("EEE, HH:mm", Locale.US) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        item {
            Column {
                Text("Trading Plan & Boss Out", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Schedule exact auto-stop duration or grant autonomous Boss Out permissions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // BOSS OUT MODE CARD
        item {
            val bossOn = session.bossOutEnabled
            Surface(
                color = if (bossOn) AmberContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    width = if (bossOn) 2.dp else 1.dp,
                    color = if (bossOn) AmberTarget else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = if (bossOn) Icons.Default.Bolt else Icons.Default.Shield,
                                contentDescription = null,
                                tint = if (bossOn) AmberTarget else CyanPulse,
                                modifier = Modifier.size(28.dp),
                            )
                            Column {
                                Text(
                                    text = if (bossOn) "BOSS OUT: ACTIVE" else "Switch to Boss Out",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (bossOn) AmberTarget else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (bossOn) {
                                        "Tracking the graph, auto-boosting accuracy, clicking controls & placing qualifying trades hands-free."
                                    } else {
                                        "Auto-boosts accuracy, tracks the chart & runs all browser/trade actions without confirmation."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = bossOn,
                            onCheckedChange = { wantOn ->
                                if (wantOn) showBossOutDialog = true else viewModel.setBossOutMode(false)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF1A1100),
                                checkedTrackColor = AmberTarget,
                            ),
                            modifier = Modifier.testTag("boss_out_switch"),
                        )
                    }

                    // Autonomous cycle & risk guardrails
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = bossLotText,
                            onValueChange = { raw ->
                                bossLotText = raw
                                raw.toDoubleOrNull()?.let { viewModel.setBossOutLotSize(it) }
                            },
                            label = { Text("Auto Lot") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = maxCapText,
                            onValueChange = { raw ->
                                maxCapText = raw
                                raw.toDoubleOrNull()?.let { viewModel.updateMaxLotCap(it) }
                            },
                            label = { Text("Max Lot Cap") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Auto-scan interval selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "AUTONOMOUS SCAN INTERVAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(0 to "Manual", 1 to "1m", 3 to "3m", 5 to "5m", 15 to "15m").forEach { (mins, label) ->
                                val selected = session.autoScanIntervalMinutes == mins
                                Surface(
                                    color = if (selected) CyanContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) CyanPulse else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.clickable { viewModel.setAutoScanInterval(mins) },
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Confidence threshold slider for auto order placement
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "MIN AI CONFIDENCE TO AUTO-TRADE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (session.accuracyBoostActive) {
                                    Surface(
                                        color = AmberContainer,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, AmberTarget.copy(alpha = 0.7f)),
                                        modifier = Modifier.testTag("accuracy_boost_badge"),
                                    ) {
                                        Text(
                                            text = "AUTO-BOOSTED",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = AmberTarget,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "${session.autoPlaceThresholdConfidence}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (session.accuracyBoostActive) AmberTarget else CyanPulse,
                                )
                            }
                        }
                        Slider(
                            value = session.autoPlaceThresholdConfidence.toFloat(),
                            onValueChange = { viewModel.setAutoPlaceConfidence(it.toInt()) },
                            valueRange = 55f..95f,
                            colors = SliderDefaults.colors(
                                thumbColor = if (session.accuracyBoostActive) AmberTarget else CyanPulse,
                                activeTrackColor = if (session.accuracyBoostActive) AmberTarget else CyanPulse,
                            ),
                        )
                    }

                    if (bossOn || session.isActive) {
                        Button(
                            onClick = { viewModel.activateKillSwitch() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonBear,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("boss_out_kill_switch"),
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("KILL SWITCH — STOP EVERYTHING", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // LIVE COUNTDOWN / ACTIVE SESSION CARD
        item {
            Surface(
                color = if (session.isActive) EmeraldContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.dp,
                    if (session.isActive) EmeraldBull.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (session.isActive) "SESSION RUNNING" else "AUTO-STOP TIMER",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (session.isActive) EmeraldBull else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = session.selectedPreset.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                        )
                    }
                    Text(
                        text = if (session.isActive) {
                            session.formatRemaining()
                        } else {
                            formatDurationPreview(session.effectiveDurationMillis)
                        },
                        style = MaterialTheme.typography.displaySmall,
                        color = if (session.isActive) EmeraldBull else MaterialTheme.colorScheme.onSurface,
                    )
                    if (session.isActive && session.stopAtMillis > 0L) {
                        Text(
                            text = "Stops automatically at ${timeFormat.format(Date(session.stopAtMillis))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    session.lastCycleMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberTarget,
                        )
                    }
                    if (session.isActive) {
                        OutlinedButton(
                            onClick = { viewModel.stopTradingSession() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("stop_plan_session_button"),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = CrimsonBear, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop Trading Session", color = CrimsonBear)
                        }
                    } else {
                        Button(
                            onClick = { viewModel.startTradingSession() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldBull,
                                contentColor = Color(0xFF002410),
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("start_plan_session_button"),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start ${session.selectedPreset.label} Plan", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // TRADING PLAN PRESET SELECTOR
        item {
            Text("Select Trading Plan", style = MaterialTheme.typography.titleLarge)
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TradingPlanPreset.entries.chunked(2).forEach { pair ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        pair.forEach { preset ->
                            val selected = session.selectedPreset == preset
                            Surface(
                                color = if (selected) CyanContainer else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) CyanPulse else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { viewModel.selectPlanPreset(preset) }
                                    .testTag("plan_preset_${preset.id}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = preset.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) CyanPulse else MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = CyanPulse,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = preset.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Custom Duration & Exact Stop Clock Picker
        if (session.selectedPreset == TradingPlanPreset.CUSTOM) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Custom Trading Duration", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customHoursText,
                                onValueChange = { raw ->
                                    customHoursText = raw
                                    val h = raw.toIntOrNull() ?: 0
                                    val m = customMinutesText.toIntOrNull() ?: 0
                                    viewModel.updateCustomDuration(h, m)
                                },
                                label = { Text("Hours") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("custom_hours_input"),
                            )
                            OutlinedTextField(
                                value = customMinutesText,
                                onValueChange = { raw ->
                                    customMinutesText = raw
                                    val h = customHoursText.toIntOrNull() ?: 0
                                    val m = raw.toIntOrNull() ?: 0
                                    viewModel.updateCustomDuration(h, m)
                                },
                                label = { Text("Minutes") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("custom_minutes_input"),
                            )
                        }
                        OutlinedButton(
                            onClick = { showStopClockPicker = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_exact_stop_time_button"),
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Or Pick Exact Stop Clock Time")
                        }
                    }
                }
            }
        }

        // Auto-stop behavior toggle
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Close All Positions When Timer Ends", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "When off, Tron AI simply stops trading and keeps open trades untouched.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = session.closeAllOnTimerEnd,
                        onCheckedChange = { viewModel.setCloseAllOnTimerEnd(it) },
                        modifier = Modifier.testTag("close_on_timer_end_switch"),
                    )
                }
            }
        }

        // Live activity log
        if (actionLog.isNotEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("SESSION & BOSS LOG", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                        actionLog.take(8).forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    // BOSS OUT ACTIVATION CONFIRMATION MODAL
    if (showBossOutDialog) {
        AlertDialog(
            onDismissRequest = { showBossOutDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = {
                Icon(Icons.Default.Warning, contentDescription = null, tint = AmberTarget, modifier = Modifier.size(30.dp))
            },
            title = { Text("Activate Boss Out Mode?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = if (liveTerminal.accountMode.equals("Real", ignoreCase = true)) CrimsonContainer else AmberContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Account detected: ${liveTerminal.accountMode.uppercase()} • Max cap: $maxLotCap lots",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (liveTerminal.accountMode.equals("Real", ignoreCase = true)) CrimsonBear else AmberTarget,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Text(
                        text = "In Boss Out Mode, Tron AI immediately boosts its accuracy bar (to 85%+ with strict SL/TP checks), tracks the live graph, opens the Web Terminal if needed, clicks safe controls, and places/closes qualifying orders inside Exness with zero confirmation popups until you turn it off or the timer ends.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "You can tap the glowing BOSS OUT pill or the red Kill Switch at any instant to stop everything.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBossOutDialog = false
                        viewModel.setBossOutMode(true)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberTarget,
                        contentColor = Color(0xFF1A1100),
                    ),
                    modifier = Modifier.testTag("confirm_boss_out_button"),
                ) {
                    Text("Activate Boss Out", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showBossOutDialog = false }) { Text("Cancel") }
            },
        )
    }

    // EXACT STOP CLOCK TIME PICKER
    if (showStopClockPicker) {
        val nowCal = Calendar.getInstance()
        val timePickerState = rememberTimePickerState(
            initialHour = (nowCal.get(Calendar.HOUR_OF_DAY) + 2) % 24,
            initialMinute = nowCal.get(Calendar.MINUTE),
        )
        AlertDialog(
            onDismissRequest = { showStopClockPicker = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Pick Auto-Stop Time") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                Button(
                    onClick = {
                        val target = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                            if (timeInMillis <= System.currentTimeMillis() + 60_000L) {
                                add(Calendar.DAY_OF_YEAR, 1)
                            }
                        }
                        val diffMin = ((target.timeInMillis - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                        viewModel.updateCustomDuration((diffMin / 60L).toInt(), (diffMin % 60L).toInt())
                        viewModel.startTradingSession(customStopAtMillis = target.timeInMillis)
                        showStopClockPicker = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPulse, contentColor = Color(0xFF001F26)),
                ) { Text("Set & Start") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showStopClockPicker = false }) { Text("Cancel") }
            },
        )
    }
}

private fun formatDurationPreview(millis: Long): String {
    val totalMin = millis / 60_000L
    val days = totalMin / 1440L
    val hours = (totalMin % 1440L) / 60L
    val mins = totalMin % 60L
    return buildString {
        if (days > 0) append("${days}d ")
        if (hours > 0 || days > 0) append("${hours}h ")
        append("${mins}m")
    }.trim()
}
