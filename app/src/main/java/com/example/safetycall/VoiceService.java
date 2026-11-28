package com.example.safetycall;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

import androidx.core.app.NotificationCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class VoiceService extends Service {

    private static final String TAG = "VoiceService";

    // Notification channels
    private static final String CHANNEL_ID       = "safecall_voice";
    private static final String ALERT_CHANNEL_ID = "safecall_alert";
    private static final int    NOTIF_ID         = 101;
    private static final int    ALERT_NOTIF_ID   = 102;

    // Timing
    private static final long RESTART_DELAY_MS = 300;
    private static final long ERROR_DELAY_MS   = 800;
    private static final long BUSY_DELAY_MS    = 2000;
    private static final long COOLDOWN_MS      = 15_000;

    // Distress keywords
    private static final List<String> KEYWORDS = Arrays.asList(
            "help", "sos", "danger", "emergency",
            "bachao", "help me", "save me", "please help",
            "call police", "bachao bachao"
    );

    // ─── State ────────────────────────────────────────────────────────────────

    private boolean isRunning       = false;

    /**
     * Set to true when a keyword fires or call becomes active. Blocks startListening() from running.
     */
    private boolean keywordDetected = false;
    private boolean isCallActive    = false;

    private long    lastTriggerMs   = 0;
    private boolean phoneInPocket   = false;

    // ─── Android objects ──────────────────────────────────────────────────────

    private final Handler mainHandler  = new Handler(Looper.getMainLooper());
    private Runnable      pendingRestart = null;

    private SpeechRecognizer speechRecognizer;
    private SensorManager    sensorManager;
    private WindowManager    windowManager;
    private View             overlayView;

    private PowerManager.WakeLock partialWakeLock; // keeps CPU alive always
    private PowerManager.WakeLock screenWakeLock;  // wakes screen on trigger

    // ─── Proximity sensor ─────────────────────────────────────────────────────

    private final SensorEventListener proximityListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            // Fix 3: use maxRange comparison — works correctly across all hardware.
            // e.values[0] == 0 is unreliable on Xiaomi/Samsung/OnePlus sensors.
            boolean nowInPocket = (e.values[0] < e.sensor.getMaximumRange());
            if (nowInPocket != phoneInPocket) {
                phoneInPocket = nowInPocket;
                Log.d(TAG, phoneInPocket ? "Pocket mode ON" : "Pocket mode OFF");
            }
        }

        @Override
        public void onAccuracyChanged(Sensor s, int a) {}
    };

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannels();
        acquirePartialWakeLock();
        registerProximitySensor();
        attachOverlayWindow();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIF_ID, buildListeningNotification());

        if (intent != null) {
            if (intent.getBooleanExtra("pause_for_call", false)) {
                isCallActive = true;
                keywordDetected = true;
                cancelPendingRestart();
                destroySpeechRecognizer();
                Log.d(TAG, "VoiceService PAUSED for active call — mic released for conversation");
                return START_STICKY;
            }

            if (intent.getBooleanExtra("resume_after_call", false)) {
                isCallActive = false;
                keywordDetected = false;
                boolean micWasOn = getSharedPreferences("SafeCall", MODE_PRIVATE)
                        .getBoolean("mic_was_on", false);
                if (micWasOn && isRunning) {
                    scheduleRestart(RESTART_DELAY_MS);
                    Log.d(TAG, "VoiceService RESUMED after call ended — listening reactivated");
                }
                return START_STICKY;
            }
        }

        // Normal start path (first launch or boot restart)
        if (!isRunning) {
            isRunning = true;
            scheduleRestart(500);
        }

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isRunning = false;
        cancelPendingRestart();
        destroySpeechRecognizer();
        detachOverlayWindow();
        releasePartialWakeLock();
        releaseScreenWakeLock();
        if (sensorManager != null) {
            sensorManager.unregisterListener(proximityListener);
        }
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    // ─── WakeLock helpers ─────────────────────────────────────────────────────

    private void acquirePartialWakeLock() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            partialWakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "SafeCall::PartialWake"
            );
            partialWakeLock.acquire(); // released in onDestroy
        }
    }

    private void releasePartialWakeLock() {
        if (partialWakeLock != null && partialWakeLock.isHeld()) {
            partialWakeLock.release();
            partialWakeLock = null;
        }
    }

    // Fix 1: screenWakeLock stored as a field so it can be properly released.
    // Old code created it as a throwaway object — GC'd before screen woke up.
    private void acquireScreenWakeLock() {
        releaseScreenWakeLock();
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            screenWakeLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                            | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "SafeCall::ScreenWake"
            );
            screenWakeLock.acquire(25_000); // 25 s — enough for user to see the screen
            Log.d(TAG, "Screen WakeLock acquired");
        }
    }

    private void releaseScreenWakeLock() {
        if (screenWakeLock != null && screenWakeLock.isHeld()) {
            screenWakeLock.release();
            screenWakeLock = null;
            Log.d(TAG, "Screen WakeLock released");
        }
    }

    // ─── Overlay window ───────────────────────────────────────────────────────

    /**
     * 1×1 invisible overlay keeps SpeechRecognizer alive when screen is off.
     * Without this, most OEM ROMs kill the recognizer session after screen-off.
     */
    private void attachOverlayWindow() {
        try {
            windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            if (windowManager == null) return;

            int type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    1, 1, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    android.graphics.PixelFormat.TRANSPARENT
            );

            overlayView = new View(this);
            overlayView.setAlpha(0f);
            windowManager.addView(overlayView, params);
            Log.d(TAG, "Overlay window attached");
        } catch (Exception e) {
            Log.w(TAG, "Overlay attach failed (SYSTEM_ALERT_WINDOW needed): " + e.getMessage());
        }
    }

    private void detachOverlayWindow() {
        try {
            if (windowManager != null && overlayView != null) {
                windowManager.removeView(overlayView);
            }
        } catch (Exception ignored) {}
        overlayView = null;
    }

    // ─── Proximity sensor ─────────────────────────────────────────────────────

    private void registerProximitySensor() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            Sensor prox = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY);
            if (prox != null) {
                // SENSOR_DELAY_UI gives faster updates so pocket state is
                // detected quickly when phone is pulled out of pocket
                sensorManager.registerListener(
                        proximityListener, prox, SensorManager.SENSOR_DELAY_UI
                );
            }
        }
    }

    // ─── Restart scheduling ───────────────────────────────────────────────────

    /**
     * Schedules a single startListening() call after delayMs.
     * Cancels any previously pending call first to prevent stacking.
     * Stacked runnables cause ERROR_RECOGNIZER_BUSY loops.
     */
    private void scheduleRestart(long delayMs) {
        cancelPendingRestart();
        pendingRestart = this::startListening;
        mainHandler.postDelayed(pendingRestart, delayMs);
    }

    private void cancelPendingRestart() {
        if (pendingRestart != null) {
            mainHandler.removeCallbacks(pendingRestart);
            pendingRestart = null;
        }
    }

    // ─── Speech recognition ───────────────────────────────────────────────────

    private void startListening() {
        if (!isRunning || keywordDetected || isCallActive) return;

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.e(TAG, "SpeechRecognizer not available on this device");
            stopSelf();
            return;
        }

        destroySpeechRecognizer();
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {

            @Override
            public void onResults(Bundle results) {
                if (keywordDetected || isCallActive) return;
                ArrayList<String> matches =
                        results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null) {
                    for (String match : matches) {
                        String lower = match.toLowerCase(Locale.ROOT);
                        Log.d(TAG, "Heard: " + lower);
                        if (containsKeyword(lower)) {
                            handleKeywordDetected();
                            return;
                        }
                    }
                }
                scheduleRestart(RESTART_DELAY_MS);
            }

            @Override
            public void onPartialResults(Bundle partial) {
                if (keywordDetected || isCallActive) return;
                ArrayList<String> matches =
                        partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null) {
                    for (String match : matches) {
                        String lower = match.toLowerCase(Locale.ROOT);
                        Log.d(TAG, "Partial Heard: " + lower);
                        if (containsKeyword(lower)) {
                            handleKeywordDetected();
                            return;
                        }
                    }
                }
            }

            @Override
            public void onError(int error) {
                Log.d(TAG, "SR error=" + errorName(error));
                if (keywordDetected || isCallActive) return;
                long delay = (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
                        ? BUSY_DELAY_MS : ERROR_DELAY_MS;
                scheduleRestart(delay);
            }

            @Override public void onReadyForSpeech(Bundle b) { Log.d(TAG, "Ready"); }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float v) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onEvent(int t, Bundle b) {}
        });

        Intent si = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        si.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        si.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        si.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        si.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        si.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
        si.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L);
        si.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L);
        si.putExtra("calling_package", getPackageName());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            si.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        }

        // Fix 3: When in pocket, give muffled audio more time to register
        // before the session times out on silence.
        if (phoneInPocket) {
            si.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L);
            si.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
            si.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 600L);
            Log.d(TAG, "Pocket mode: extended silence thresholds active");
        }

        try {
            speechRecognizer.startListening(si);
        } catch (Exception e) {
            Log.e(TAG, "startListening failed: " + e.getMessage());
            scheduleRestart(ERROR_DELAY_MS);
        }
    }

    private void destroySpeechRecognizer() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    // ─── Keyword matching ─────────────────────────────────────────────────────

    /**
     * Word-boundary aware matching.
     * Padding with spaces prevents "helpful" matching "help",
     * or "dangerous" matching "danger".
     */
    private boolean containsKeyword(String lower) {
        String cleaned = lower.replaceAll("[^a-z0-9 ]", "");
        String padded = " " + cleaned + " ";
        for (String kw : KEYWORDS) {
            if (padded.contains(" " + kw + " ")) {
                Log.d(TAG, "Keyword matched: [" + kw + "]");
                return true;
            }
        }
        return false;
    }

    // ─── Keyword detected ─────────────────────────────────────────────────────

    private void handleKeywordDetected() {
        long now = System.currentTimeMillis();
        if (now - lastTriggerMs < COOLDOWN_MS) {
            Log.d(TAG, "Cooldown active — ignoring trigger");
            scheduleRestart(RESTART_DELAY_MS);
            return;
        }
        lastTriggerMs = now;

        keywordDetected = true;
        isCallActive = true;
        cancelPendingRestart();
        destroySpeechRecognizer();
        Log.d(TAG, "Mic STOPPED — waiting for user to press SOS or volume keys to re-arm");

        launchIncomingCall();
    }

    // ─── Launch incoming call ─────────────────────────────────────────────────

    private void launchIncomingCall() {
        // Fix 1: Properly stored WakeLock — not a throwaway object.
        acquireScreenWakeLock();

        Intent callIntent = new Intent(this, IncomingCallActivity.class);
        callIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
        );

        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
        }

        String contactName = getSharedPreferences("SafeCall", MODE_PRIVATE)
                .getString("name", "Emergency Contact");

        // Fix 1: fullScreenIntent is the reliable path for screen-off launch.
        // Direct startActivity() is blocked from background on Android 10+.
        // fullScreenIntent bypasses that restriction via the notification system.
        // VISIBILITY_PUBLIC ensures it shows ON the lock screen, not behind it.
        Notification callNotif = new NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_call)
                .setContentTitle("📞 " + contactName)
                .setContentText("Incoming call")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(
                        PendingIntent.getActivity(this, 0, callIntent, pendingFlags),
                        true
                )
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .build();

        NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(ALERT_NOTIF_ID, callNotif);
            Log.d(TAG, "Full-screen notification posted");
        }

        // Also attempt direct startActivity — succeeds when app is in foreground.
        // Silently fails on screen-off Android 10+ — fullScreenIntent handles it.
        try {
            startActivity(callIntent);
            Log.d(TAG, "Direct startActivity succeeded");
        } catch (Exception e) {
            Log.d(TAG, "Direct startActivity blocked — fullScreenIntent handles it");
        }
    }

    // ─── Notification helpers ─────────────────────────────────────────────────

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel listening = new NotificationChannel(
                    CHANNEL_ID, "SafeCall Listening", NotificationManager.IMPORTANCE_LOW
            );
            listening.setShowBadge(false);
            listening.setSound(null, null);

            NotificationChannel alert = new NotificationChannel(
                    ALERT_CHANNEL_ID, "SafeCall Emergency", NotificationManager.IMPORTANCE_HIGH
            );
            alert.enableVibration(true);
            alert.setBypassDnd(true);
            // Fix 1: PUBLIC visibility required for fullScreenIntent to show on lock screen
            alert.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(listening);
                nm.createNotificationChannel(alert);
            }
        }
    }

    private Notification buildListeningNotification() {
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("SafeCall is protecting you")
                .setContentText("Listening for distress words")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(
                        this, 0,
                        new Intent(this, SosActivity.class),
                        pendingFlags
                ))
                .build();
    }

    // ─── Error name helper ────────────────────────────────────────────────────

    private String errorName(int code) {
        switch (code) {
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:          return "NETWORK_TIMEOUT";
            case SpeechRecognizer.ERROR_NETWORK:                  return "NETWORK";
            case SpeechRecognizer.ERROR_AUDIO:                    return "AUDIO";
            case SpeechRecognizer.ERROR_SERVER:                   return "SERVER";
            case SpeechRecognizer.ERROR_CLIENT:                   return "CLIENT";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:           return "SPEECH_TIMEOUT";
            case SpeechRecognizer.ERROR_NO_MATCH:                 return "NO_MATCH";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:          return "BUSY";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "PERMISSIONS";
            default:                                              return "UNKNOWN(" + code + ")";
        }
    }
}
