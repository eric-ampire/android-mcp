package com.ericampire.demo.garage.functions

import androidx.appfunctions.AppFunctionSerializable
import com.ericampire.demo.garage.data.ReminderRecord
import com.ericampire.demo.garage.data.VehicleRecord

/** A vehicle owned by the user. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class Vehicle(
    /** Unique identifier to pass to the other functions. */
    val vehicleId: String,
    /** Name the user calls the vehicle, for example "Jet ski". */
    val name: String,
    /** Short description of the model. */
    val model: String,
)

/** Current status of a vehicle. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class VehicleStatus(
    /** Unique identifier of the vehicle. */
    val vehicleId: String,
    /** Name the user calls the vehicle. */
    val name: String,
    /** "FUEL" or "BATTERY". */
    val energyType: String,
    /** Fuel or battery level, from 0 to 100. Below 30 needs attention before a trip. */
    val energyPercent: Int,
    /** Estimated remaining range in kilometers. */
    val rangeKm: Int,
    /** True if the vehicle is locked. */
    val isLocked: Boolean,
    /** Where the vehicle is parked. */
    val location: String,
    /** Days until the next scheduled service. Negative means the service is overdue. */
    val nextServiceInDays: Int,
)

/** A maintenance reminder for a vehicle. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class Reminder(
    /** Unique identifier of the reminder. */
    val reminderId: String,
    /** Identifier of the vehicle this reminder is about. */
    val vehicleId: String,
    /** What needs to be done, for example "Refuel before Saturday". */
    val title: String,
    /** Days until the reminder is due, or null if it has no due date. */
    val dueInDays: Int?,
)

internal fun VehicleRecord.toVehicle() = Vehicle(vehicleId = id, name = name, model = model)

internal fun VehicleRecord.toStatus() =
    VehicleStatus(
        vehicleId = id,
        name = name,
        energyType = energyType.name,
        energyPercent = energyPercent,
        rangeKm = rangeKm,
        isLocked = isLocked,
        location = location,
        nextServiceInDays = nextServiceInDays,
    )

internal fun ReminderRecord.toReminder() =
    Reminder(reminderId = id, vehicleId = vehicleId, title = title, dueInDays = dueInDays)
