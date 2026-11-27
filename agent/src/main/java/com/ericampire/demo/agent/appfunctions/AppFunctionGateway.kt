package com.ericampire.demo.agent.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionException
import androidx.appfunctions.AppFunctionManager
import androidx.appfunctions.AppFunctionSearchSpec
import androidx.appfunctions.ExecuteAppFunctionRequest
import androidx.appfunctions.ExecuteAppFunctionResponse
import androidx.appfunctions.ExecuteAppFunctionResponse.Success.Companion.PROPERTY_RETURN_VALUE
import androidx.appfunctions.metadata.AppFunctionMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** An app that exposes AppFunctions, with the instructions it wrote for agents. */
data class ConnectedApp(
    val packageName: String,
    val label: String,
    val instructions: String?,
    val functions: List<AppFunctionMetadata>,
)

/** Outcome of one AppFunction call, already formatted for the model. */
sealed interface FunctionCallResult {
    data class Success(val json: String) : FunctionCallResult

    data class Failure(val message: String) : FunctionCallResult
}

/**
 * The agent's door to the platform registry: discovers the AppFunctions other apps registered
 * and executes them. Needs EXECUTE_APP_FUNCTIONS (see ShellIdentityInstrumentation).
 */
class AppFunctionGateway(private val context: Context) {
    private val manager: AppFunctionManager? = AppFunctionManager.getInstance(context)
    private val inputConverter = InputToAppFunctionData()
    private val outputConverter = AppFunctionDataToJson()

    val isSupported: Boolean get() = manager != null

    /**
     * Lists the apps that expose enabled AppFunctions, the agent app itself excluded.
     * A function an app disabled at runtime is never offered to the model.
     */
    suspend fun discover(): List<ConnectedApp> {
        val manager = manager ?: return emptyList()
        val functions =
            manager.searchAppFunctions(AppFunctionSearchSpec())
                .filter { it.packageName != context.packageName }
                .distinctBy { it.packageName to it.id }
        if (functions.isEmpty()) return emptyList()

        val enabledNames =
            manager.getAppFunctionStates(functions.map { it.name })
                .filter { it.isEnabled }
                .map { it.functionName }
                .toSet()

        return functions
            .filter { it.name in enabledNames }
            .groupBy { it.packageMetadata }
            .map { (packageMetadata, appFunctions) ->
                ConnectedApp(
                    packageName = packageMetadata.packageName,
                    label = labelOf(packageMetadata.packageName),
                    instructions =
                        runCatching { packageMetadata.resolveAppFunctionAppMetadata(context)?.instructions }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() },
                    functions = appFunctions,
                )
            }
            .sortedBy { it.label }
    }

    /** Executes [function] with the arguments the model produced and returns JSON for the model. */
    suspend fun execute(
        function: AppFunctionMetadata,
        arguments: JsonObject,
    ): FunctionCallResult {
        val manager = manager ?: return FunctionCallResult.Failure("AppFunctions are not supported on this device.")
        val parameters =
            inputConverter(function.parameters, function.components, arguments.toPlainMap())
                .getOrElse { return FunctionCallResult.Failure("Invalid arguments: ${it.message}") }

        val request =
            ExecuteAppFunctionRequest(
                targetPackageName = function.packageName,
                functionIdentifier = function.id,
                functionParameters = parameters,
            )
        return try {
            when (val response = manager.executeAppFunction(request)) {
                is ExecuteAppFunctionResponse.Success ->
                    FunctionCallResult.Success(
                        outputConverter(
                            PROPERTY_RETURN_VALUE,
                            response.returnValue,
                            function.response.valueType,
                            function.components,
                        ),
                    )
                is ExecuteAppFunctionResponse.Error -> FunctionCallResult.Failure(format(response.error))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FunctionCallResult.Failure(format(e))
        }
    }

    /** Keeps the exception type and message: the model uses both to decide how to recover. */
    private fun format(error: Throwable): String {
        var current: Throwable? = error
        while (current != null) {
            if (current is AppFunctionException) {
                val message = current.errorMessage ?: current.message ?: "No message"
                return "${current.javaClass.simpleName}: $message"
            }
            current = current.cause
        }
        return "${error.javaClass.simpleName}: ${error.message ?: "No message"}"
    }

    private fun labelOf(packageName: String): String =
        try {
            val packageManager = context.packageManager
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (e: Exception) {
            packageName
        }
}

/** Converts the model's JSON arguments into the plain Kotlin values InputToAppFunctionData expects. */
internal fun JsonObject.toPlainMap(): Map<String, Any> =
    mapNotNull { (key, value) -> value.toPlainValue()?.let { key to it } }.toMap()

private fun JsonElement.toPlainValue(): Any? =
    when (this) {
        is JsonNull -> null
        is JsonObject -> toPlainMap()
        is JsonArray -> mapNotNull { it.toPlainValue() }
        is JsonPrimitive ->
            when {
                isString -> content
                booleanOrNull != null -> booleanOrNull
                longOrNull != null -> longOrNull
                doubleOrNull != null -> doubleOrNull
                else -> content
            }
    }
