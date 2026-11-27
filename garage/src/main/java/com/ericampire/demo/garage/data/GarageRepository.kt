package com.ericampire.demo.garage.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** Kind of energy a vehicle runs on. */
enum class EnergyType { FUEL, BATTERY }

/** A vehicle in the user's garage. Demo data only, kept in memory. */
data class VehicleRecord(
    val id: String,
    val name: String,
    val model: String,
    val energyType: EnergyType,
    val energyPercent: Int,
    val rangeKm: Int,
    val isLocked: Boolean,
    val location: String,
    val nextServiceInDays: Int,
)

/** A maintenance reminder attached to a vehicle. */
data class ReminderRecord(
    val id: String,
    val vehicleId: String,
    val title: String,
    val dueInDays: Int?,
)

/** One line of the activity log: what an agent asked the app to do. */
data class ActivityEntry(
    val timestampMillis: Long,
    val description: String,
)

/** Snapshot of everything the Garage UI shows. */
data class GarageState(
    val vehicles: List<VehicleRecord>,
    val reminders: List<ReminderRecord>,
    val activity: List<ActivityEntry>,
)

/**
 * Single source of truth shared by the UI and the AppFunctionService.
 *
 * Both run in the same process, so when an agent calls a function the open screen updates live.
 * State is in memory: it resets when the process dies, which is fine for a stage demo.
 */
object GarageRepository {
    private val initialVehicles =
        listOf(
            VehicleRecord(
                id = "jet-ski",
                name = "Jet ski",
                model = "Personal watercraft, 3 seats",
                energyType = EnergyType.FUEL,
                energyPercent = 18,
                rangeKm = 22,
                isLocked = false,
                location = "Marina, dock B",
                nextServiceInDays = 4,
            ),
            VehicleRecord(
                id = "snowmobile",
                name = "Snowmobile",
                model = "Backcountry snowmobile",
                energyType = EnergyType.FUEL,
                energyPercent = 85,
                rangeKm = 160,
                isLocked = true,
                location = "Garage",
                nextServiceInDays = 60,
            ),
            VehicleRecord(
                id = "e-motorcycle",
                name = "Electric motorcycle",
                model = "Electric dual-sport motorcycle",
                energyType = EnergyType.BATTERY,
                energyPercent = 64,
                rangeKm = 95,
                isLocked = true,
                location = "Garage",
                nextServiceInDays = -3,
            ),
        )

    private val _state =
        MutableStateFlow(
            GarageState(vehicles = initialVehicles, reminders = emptyList(), activity = emptyList()),
        )
    val state: StateFlow<GarageState> = _state.asStateFlow()

    fun vehicles(): List<VehicleRecord> = _state.value.vehicles

    fun vehicle(vehicleId: String): VehicleRecord? = _state.value.vehicles.firstOrNull { it.id == vehicleId }

    fun reminders(vehicleId: String?): List<ReminderRecord> =
        _state.value.reminders.filter { vehicleId == null || it.vehicleId == vehicleId }

    fun setLocked(
        vehicleId: String,
        locked: Boolean,
    ): VehicleRecord? {
        var updated: VehicleRecord? = null
        _state.update { current ->
            current.copy(
                vehicles =
                    current.vehicles.map { vehicle ->
                        if (vehicle.id == vehicleId) vehicle.copy(isLocked = locked).also { updated = it } else vehicle
                    },
            )
        }
        return updated
    }

    fun addReminder(
        vehicleId: String,
        title: String,
        dueInDays: Int?,
    ): ReminderRecord {
        val reminder =
            ReminderRecord(
                id = UUID.randomUUID().toString().take(8),
                vehicleId = vehicleId,
                title = title,
                dueInDays = dueInDays,
            )
        _state.update { it.copy(reminders = it.reminders + reminder) }
        return reminder
    }

    fun completeReminder(reminderId: String) {
        _state.update { current -> current.copy(reminders = current.reminders.filterNot { it.id == reminderId }) }
    }

    /** Records a function call so the audience can see what the agent did inside the app. */
    fun log(description: String) {
        _state.update { current ->
            val entry = ActivityEntry(System.currentTimeMillis(), description)
            current.copy(activity = (listOf(entry) + current.activity).take(MAX_ACTIVITY))
        }
    }

    /** Puts the demo data back to its initial state between rehearsals. */
    fun reset() {
        _state.value = GarageState(vehicles = initialVehicles, reminders = emptyList(), activity = emptyList())
    }

    private const val MAX_ACTIVITY = 20
}
