package org.fossify.phone.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.CallAudioState
import android.util.Log
import org.fossify.phone.helpers.CallManager

/**
 * Simple external API to control in-call audio route when Fossify Phone is the active in-call app.
 * Usage:
 *   adb shell am broadcast -a org.fossify.phone.action.SET_AUDIO_ROUTE --es route speaker
 * route: speaker | earpiece | bluetooth | wired_headset | wired_or_earpiece
 */
class AudioRouteControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SET_AUDIO_ROUTE -> handleRoute(intent)
            ACTION_SET_MUTE -> handleMute(intent)
            else -> return
        }
    }

    private fun handleRoute(intent: Intent) {
        val routeStr = (intent.getStringExtra(EXTRA_ROUTE) ?: "").trim().lowercase()
        val route = when (routeStr) {
            "speaker" -> CallAudioState.ROUTE_SPEAKER
            "earpiece", "phone" -> CallAudioState.ROUTE_EARPIECE
            "bluetooth", "bt", "watch" -> CallAudioState.ROUTE_BLUETOOTH
            "wired_headset", "headset", "wired" -> CallAudioState.ROUTE_WIRED_HEADSET
            "wired_or_earpiece" -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
            else -> null
        }
        if (route == null) {
            Log.w(TAG, "Unknown route '$routeStr'")
            return
        }
        val supported = CallManager.getSupportedAudioRoutes().map { it.route }
        Log.i(TAG, "SET_AUDIO_ROUTE request route=$routeStr resolved=$route supported=$supported")
        CallManager.setAudioRoute(route)
    }

    private fun handleMute(intent: Intent) {
        val current = CallManager.isMuted()
        val target = when {
            intent.hasExtra(EXTRA_MUTE) -> intent.getBooleanExtra(EXTRA_MUTE, current)
            intent.getStringExtra(EXTRA_MUTE_MODE)?.trim()?.lowercase() == "toggle" -> !current
            intent.getStringExtra(EXTRA_MUTE_MODE)?.trim()?.lowercase() == "mute" -> true
            intent.getStringExtra(EXTRA_MUTE_MODE)?.trim()?.lowercase() == "unmute" -> false
            else -> !current
        }
        Log.i(TAG, "SET_MUTE request current=$current target=$target")
        CallManager.setMuted(target)
    }

    companion object {
        const val ACTION_SET_AUDIO_ROUTE = "org.fossify.phone.action.SET_AUDIO_ROUTE"
        const val ACTION_SET_MUTE = "org.fossify.phone.action.SET_MUTE"
        const val EXTRA_ROUTE = "route"
        const val EXTRA_MUTE = "mute"
        const val EXTRA_MUTE_MODE = "mode"
        private const val TAG = "FossifyAudioRouteAPI"
    }
}
