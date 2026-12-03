package com.tsuyoku.steps

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord

/** What stops a step source from working, if anything. */
enum class StepProblem {
    /** Health Connect isn't on this phone and can't be installed here. */
    UNAVAILABLE,
    /** Health Connect is installed but needs an update (or isn't installed yet). */
    NEEDS_INSTALL_OR_UPDATE,
    /** The permission hasn't been granted. */
    NO_PERMISSION,
    /** The phone has no step sensor. */
    NO_SENSOR,
}

/** Availability and permission checks for both step sources. */
object StepAccess {
    const val HEALTH_CONNECT_PACKAGE = "com.google.android.apps.healthdata"

    /** Only step totals are read: nothing is ever written. */
    val healthPermissions: Set<String> = setOf(HealthPermission.getReadPermission(StepsRecord::class))

    fun healthConnectContract() = PermissionController.createRequestPermissionResultContract()

    /** Null when Health Connect can be used (permission aside). */
    fun healthConnectProblem(context: Context): StepProblem? = when (HealthConnectClient.getSdkStatus(context, HEALTH_CONNECT_PACKAGE)) {
        HealthConnectClient.SDK_AVAILABLE -> null
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> StepProblem.NEEDS_INSTALL_OR_UPDATE
        else -> StepProblem.UNAVAILABLE
    }

    suspend fun hasHealthPermission(context: Context): Boolean = runCatching {
        HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(healthPermissions)
    }.getOrDefault(false)

    /** Opens the Play Store page to install or update Health Connect. */
    fun installHealthConnectIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$HEALTH_CONNECT_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"))
            .setPackage("com.android.vending")

    fun hasStepSensor(context: Context): Boolean =
        (context.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** ACTIVITY_RECOGNITION is a runtime permission from Android 10. */
    val activityPermission: String? = if (Build.VERSION.SDK_INT >= 29) Manifest.permission.ACTIVITY_RECOGNITION else null

    fun hasActivityPermission(context: Context): Boolean =
        activityPermission == null || ContextCompat.checkSelfPermission(context, activityPermission) == PackageManager.PERMISSION_GRANTED
}
