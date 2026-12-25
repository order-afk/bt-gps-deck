package app.btgpsdeck.phone

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED

fun Context.has(permission: String) = checkSelfPermission(permission) == PERMISSION_GRANTED

fun Context.mayUseBluetooth() = has(BLUETOOTH_CONNECT)

/** "While in use" is not enough: the phone is in a pocket when the tablet calls. */
fun Context.mayUseLocation() = has(ACCESS_FINE_LOCATION) && has(ACCESS_BACKGROUND_LOCATION)
