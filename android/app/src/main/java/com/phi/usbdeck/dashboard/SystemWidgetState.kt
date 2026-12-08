package com.phi.usbdeck.dashboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import java.time.LocalDate
import java.time.ZonedDateTime

/** Each caller owns its state: system updates do not invalidate USB or volume controls. */
@Composable
private fun <T> rememberSystemValue(
    actions: List<String>,
    read: (Context, Intent?) -> T
): State<T> {
    val context = LocalContext.current.applicationContext
    val currentReader by rememberUpdatedState(read)
    val state = remember(context) { mutableStateOf(read(context, null)) }
    LifecycleStartEffect(context, actions) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                state.value = currentReader(context, intent)
            }
        }
        val filter = IntentFilter().apply { actions.forEach(::addAction) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Refresh immediately on every foreground entry, including after time/date/time-zone changes.
        state.value = currentReader(context, null)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    return state
}

@Composable
fun rememberPhoneBattery(): State<PhoneBattery> = rememberSystemValue(
    listOf(Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED)
) { context, changed ->
    val intent = changed?.takeIf { it.action == Intent.ACTION_BATTERY_CHANGED }
        ?: context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    batteryFromValues(
        intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1,
        intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1,
        intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1,
        intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
    )
}

@Composable
fun rememberMinuteClock(): State<ZonedDateTime> = rememberSystemValue(
    listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED)
) { _, _ -> ZonedDateTime.now() }

@Composable
fun rememberToday(): State<LocalDate> = rememberSystemValue(
    listOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
) { _, _ -> LocalDate.now() }
