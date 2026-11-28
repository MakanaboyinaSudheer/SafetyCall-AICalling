package com.example.safetycall;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.appcompat.app.AppCompatActivity;

public class SosActivity extends AppCompatActivity {

    private static final String TAG     = "SosActivity";
    private static final long   HOLD_MS = 1500;

    private SharedPreferences pref;
    private Button            sosButton;
    private ToggleButton      micToggle;

    private long     volumeDownTime = 0;
    private long     volumeUpTime   = 0;
    private Runnable volumeRunnable = null;
    private final Handler volumeHandler = new Handler(Looper.getMainLooper());

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sos);

        pref      = getSharedPreferences("SafeCall", MODE_PRIVATE);
        sosButton = findViewById(R.id.sosBtn);
        micToggle = findViewById(R.id.micToggle);

        String name = pref.getString("name", "");
        if (!name.isEmpty()) {
            Toast.makeText(this, "Protected by " + name, Toast.LENGTH_SHORT).show();
        }

        sosButton.setOnClickListener(v -> triggerSOS());
        micToggle.setOnCheckedChangeListener(this::handleMicToggle);
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Only sync the toggle UI — do NOT re-arm or restart VoiceService here.
        // Mic only re-arms when user explicitly presses SOS button or volume keys.
        boolean wasOn = pref.getBoolean("mic_was_on", false);
        if (micToggle.isChecked() != wasOn) {
            micToggle.setOnCheckedChangeListener(null);
            micToggle.setChecked(wasOn);
            micToggle.setOnCheckedChangeListener(this::handleMicToggle);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (volumeRunnable != null) {
            volumeHandler.removeCallbacks(volumeRunnable);
        }
    }

    // ─── Mic toggle ───────────────────────────────────────────────────────────

    private void handleMicToggle(CompoundButton btn, boolean isChecked) {
        pref.edit().putBoolean("mic_was_on", isChecked).apply();
        Intent svc = new Intent(this, VoiceService.class);
        if (isChecked) {
            startService(svc);
            Toast.makeText(this,
                    "Voice detection ON — say HELP, SOS, DANGER",
                    Toast.LENGTH_SHORT).show();
        } else {
            stopService(svc);
            Toast.makeText(this, "Voice detection OFF", Toast.LENGTH_SHORT).show();
        }
    }

    // ─── SOS trigger ─────────────────────────────────────────────────────────

    void triggerSOS() {
        Log.d(TAG, "triggerSOS()");
        if (pref.getString("contact", "").isEmpty()) {
            Toast.makeText(this, "No emergency contact saved!", Toast.LENGTH_LONG).show();
            return;
        }
        openFakeIncomingCall();
    }

    /**
     * Sends resume_after_call intent to VoiceService.
     * Resets keywordDetected = false and schedules a fresh startListening().
     * Only called when user explicitly triggers SOS — never called automatically.
     */
    private void reArmMic() {
        if (pref.getBoolean("mic_was_on", false)) {
            Intent svc = new Intent(this, VoiceService.class);
            svc.putExtra("resume_after_call", true);
            startService(svc);
            Log.d(TAG, "Mic re-armed by explicit user action");
        }
    }

    private void openFakeIncomingCall() {
        try {
            Intent intent = new Intent(this, IncomingCallActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to open IncomingCallActivity: " + e.getMessage(), e);
            Toast.makeText(this,
                    "Could not open call screen: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    // ─── Volume key shortcut ──────────────────────────────────────────────────

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        long now = System.currentTimeMillis();

        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumeDownTime = now;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            volumeUpTime = now;
        } else {
            return super.onKeyDown(keyCode, event);
        }

        // Both keys pressed within 300 ms of each other — start hold timer
        if (volumeDownTime > 0 && volumeUpTime > 0
                && Math.abs(volumeDownTime - volumeUpTime) < 300) {

            if (volumeRunnable != null) {
                volumeHandler.removeCallbacks(volumeRunnable);
            }

            volumeRunnable = () -> {
                if (!micToggle.isChecked()) {
                    // Mic was off — just turn it on, don't trigger SOS yet
                    micToggle.setChecked(true);
                    Toast.makeText(SosActivity.this,
                            "Voice detection activated",
                            Toast.LENGTH_SHORT).show();
                } else {
                    // Mic already on — re-arm it and trigger SOS
                    // reArmMic() is called inside triggerSOS()
                    triggerSOS();
                }
            };

            volumeHandler.postDelayed(volumeRunnable, HOLD_MS);
        }

        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN
                && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
            return super.onKeyUp(keyCode, event);
        }

        // Key released before hold completes — cancel the pending action
        if (volumeRunnable != null) {
            volumeHandler.removeCallbacks(volumeRunnable);
            volumeRunnable = null;
        }

        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) volumeDownTime = 0;
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP)   volumeUpTime   = 0;

        return true;
    }
}
