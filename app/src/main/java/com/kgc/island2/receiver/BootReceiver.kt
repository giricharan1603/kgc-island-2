package com.kgc.island2.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kgc.island2.engine.IslandStateEngine

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            try {
                IslandStateEngine.loadPersistedPreferences(context)
            } catch (e: Exception) {
            }
        }
    }
}