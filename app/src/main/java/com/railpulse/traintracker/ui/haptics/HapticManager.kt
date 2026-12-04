package com.railpulse.traintracker.ui.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class HapticEvent {
    SELECTION_TICK,
    SEARCH_TRIGGERED,
    SEATS_FOUND,
    WAITLIST_ALERT,
    ROUTE_SAVED
}

class HapticManager(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun perform(event: HapticEvent, enabled: Boolean = true) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        when (event) {
            HapticEvent.SELECTION_TICK -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                } else {
                    vib.vibrate(VibrationEffect.createOneShot(14, 80))
                }
            }
            HapticEvent.SEARCH_TRIGGERED -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                } else {
                    vib.vibrate(VibrationEffect.createOneShot(22, 130))
                }
            }
            HapticEvent.SEATS_FOUND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
                } else {
                    vib.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0, 35, 60, 45), intArrayOf(0, 160, 0, 220), -1)
                    )
                }
            }
            HapticEvent.WAITLIST_ALERT -> {
                vib.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 30, 50, 30), intArrayOf(0, 100, 0, 90), -1)
                )
            }
            HapticEvent.ROUTE_SAVED -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
                } else {
                    vib.vibrate(VibrationEffect.createOneShot(40, 200))
                }
            }
        }
    }
}
