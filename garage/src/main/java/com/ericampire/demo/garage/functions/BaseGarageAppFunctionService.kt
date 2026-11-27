package com.ericampire.demo.garage.functions

import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import com.ericampire.demo.garage.data.GarageRepository

/**
 * The Garage app's "MCP server": every function below becomes a tool that an approved agent can
 * discover through the platform registry and execute without opening the app.
 *
 * KDoc is the prompt: it is what the model reads to pick a function and fill its parameters,
 * including the required call order and what to do after each error.
 */
@AppFunctionServiceEntryPoint(
    serviceName = "GarageAppFunctionService",
    appFunctionXmlFileName = "garage_app_function_service",
)
abstract class BaseGarageAppFunctionService : AppFunctionService() {
    /**
     * Lists every vehicle in the user's garage.
     * Required workflow: call this first to turn a vehicle name ("my jet ski") into a vehicleId.
     *
     * @return All vehicles with their vehicleId, name and model.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listVehicles(): List<Vehicle> {
        GarageRepository.log("listVehicles()")
        return GarageRepository.vehicles().map { it.toVehicle() }
    }

    /**
     * Gets the current status of one vehicle: energy level, range, lock state, location and
     * service schedule.
     * Required workflow: call "listVehicles" first to obtain a valid vehicleId.
     *
     * @param vehicleId Identifier returned by listVehicles.
     * @return The vehicle status.
     * @throws AppFunctionElementNotFoundException If no vehicle matches vehicleId. If thrown, call
     *   "listVehicles" and ask the user which vehicle they mean.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getVehicleStatus(vehicleId: String): VehicleStatus {
        GarageRepository.log("getVehicleStatus($vehicleId)")
        val vehicle = GarageRepository.vehicle(vehicleId) ?: throw vehicleNotFound(vehicleId)
        return vehicle.toStatus()
    }

    /**
     * Locks or unlocks a vehicle remotely.
     * Required workflow: call "listVehicles" first to obtain a valid vehicleId.
     *
     * @param vehicleId Identifier returned by listVehicles.
     * @param locked True to lock the vehicle, false to unlock it.
     * @return The updated vehicle status.
     * @throws AppFunctionElementNotFoundException If no vehicle matches vehicleId. If thrown, call
     *   "listVehicles" and ask the user which vehicle they mean.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setVehicleLock(
        vehicleId: String,
        locked: Boolean,
    ): VehicleStatus {
        GarageRepository.log("setVehicleLock($vehicleId, locked = $locked)")
        val vehicle = GarageRepository.setLocked(vehicleId, locked) ?: throw vehicleNotFound(vehicleId)
        return vehicle.toStatus()
    }

    /**
     * Adds a maintenance reminder for a vehicle, for example "Refuel before Saturday".
     * Required workflow: call "listReminders" first and do not add a reminder that already exists.
     *
     * @param vehicleId Identifier returned by listVehicles.
     * @param title What needs to be done. Short, starts with a verb. Cannot be blank.
     * @param dueInDays Optional number of days until it is due. Omit if the user gave no date.
     * @return The created reminder.
     * @throws AppFunctionInvalidArgumentException If title is blank. If thrown, ask the user what
     *   the reminder should say.
     * @throws AppFunctionElementNotFoundException If no vehicle matches vehicleId. If thrown, call
     *   "listVehicles" and ask the user which vehicle they mean.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun addReminder(
        vehicleId: String,
        title: String,
        dueInDays: Int? = null,
    ): Reminder {
        GarageRepository.log("addReminder($vehicleId, \"$title\", dueInDays = $dueInDays)")
        if (title.isBlank()) {
            throw AppFunctionInvalidArgumentException("The reminder title cannot be blank.")
        }
        if (dueInDays != null && dueInDays < 0) {
            throw AppFunctionInvalidArgumentException("dueInDays cannot be negative. Use 0 for today.")
        }
        GarageRepository.vehicle(vehicleId) ?: throw vehicleNotFound(vehicleId)
        return GarageRepository.addReminder(vehicleId, title.trim(), dueInDays).toReminder()
    }

    /**
     * Lists the open maintenance reminders.
     *
     * @param vehicleId Optional identifier returned by listVehicles. Omit it to list the
     *   reminders of every vehicle.
     * @return The open reminders. An empty list means nothing is pending.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listReminders(vehicleId: String? = null): List<Reminder> {
        GarageRepository.log("listReminders(${vehicleId ?: "all"})")
        return GarageRepository.reminders(vehicleId).map { it.toReminder() }
    }

    private fun vehicleNotFound(vehicleId: String) =
        AppFunctionElementNotFoundException(
            "No vehicle with vehicleId '$vehicleId'. Call listVehicles to get valid identifiers.",
        )
}
