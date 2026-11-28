package com.example.safetycall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!"android.intent.action.BOOT_COMPLETED".equals(action) && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        if (context.getSharedPreferences("SafeCall", 0).getBoolean("mic_was_on", false)) {
            Log.d(TAG, "Boot detected — restarting VoiceService (was ON before reboot)");
            context.startForegroundService(new Intent(context, VoiceService.class));
            return;
        }
        Log.d(TAG, "Boot detected — VoiceService was OFF, not restarting");
    }
}
