package com.ericampire.demo.garage

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ericampire.demo.garage.data.ActivityEntry
import com.ericampire.demo.garage.data.GarageRepository
import com.ericampire.demo.garage.data.GarageState
import com.ericampire.demo.garage.data.ReminderRecord
import com.ericampire.demo.garage.data.VehicleRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) {
                val state by GarageRepository.state.collectAsStateWithLifecycle()
                GarageScreen(
                    state = state,
                    onReset = GarageRepository::reset,
                    onCompleteReminder = GarageRepository::completeReminder,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GarageScreen(
    state: GarageState,
    onReset: () -> Unit,
    onCompleteReminder: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Garage") },
                actions = { TextButton(onClick = onReset) { Text("Reset demo") } },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle("Vehicles") }
            items(state.vehicles, key = { it.id }) { VehicleCard(it) }

            item { SectionTitle("Reminders") }
            if (state.reminders.isEmpty()) {
                item { Text("Nothing pending.", style = MaterialTheme.typography.bodyMedium) }
            }
            items(state.reminders, key = { it.id }) { reminder ->
                ReminderRow(
                    reminder = reminder,
                    vehicleName = state.vehicles.firstOrNull { it.id == reminder.vehicleId }?.name ?: reminder.vehicleId,
                    onComplete = { onCompleteReminder(reminder.id) },
                )
            }

            item { SectionTitle("Called by an agent") }
            if (state.activity.isEmpty()) {
                item { Text("No AppFunction call yet.", style = MaterialTheme.typography.bodyMedium) }
            }
            items(state.activity) { ActivityRow(it) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun VehicleCard(vehicle: VehicleRecord) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(vehicle.name, style = MaterialTheme.typography.titleMedium)
                    Text(vehicle.model, style = MaterialTheme.typography.bodySmall)
                }
                AssistChip(
                    onClick = {},
                    label = { Text(if (vehicle.isLocked) "Locked" else "Unlocked") },
                )
            }
            val energyLabel = if (vehicle.energyType.name == "BATTERY") "Battery" else "Fuel"
            Text("$energyLabel ${vehicle.energyPercent}% · ${vehicle.rangeKm} km range")
            LinearProgressIndicator(
                progress = { vehicle.energyPercent / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = if (vehicle.energyPercent < 30) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Text("${vehicle.location} · ${serviceLabel(vehicle.nextServiceInDays)}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun serviceLabel(days: Int): String =
    when {
        days < 0 -> "Service overdue by ${-days} days"
        days == 0 -> "Service due today"
        else -> "Service in $days days"
    }

@Composable
private fun ReminderRow(
    reminder: ReminderRecord,
    vehicleName: String,
    onComplete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(reminder.title, style = MaterialTheme.typography.bodyLarge)
                val due = reminder.dueInDays?.let { if (it == 0) " · today" else " · in $it days" } ?: ""
                Text("$vehicleName$due", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onComplete) { Text("Done") }
        }
    }
}

@Composable
private fun ActivityRow(entry: ActivityEntry) {
    Row {
        Text(timeFormat.format(Date(entry.timestampMillis)), style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.width(12.dp))
        Text(entry.description, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
