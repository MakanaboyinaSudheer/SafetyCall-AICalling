package com.example.safetycall;

import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * IncomingCallActivity — Shows the incoming call screen with persona chips, ringtone, and vibration.
 */
public class IncomingCallActivity extends AppCompatActivity {

    private MediaPlayer ringtonePlayer;
    private Vibrator vibrator;
    private TextView nameView;
    private TextView labelView;
    private TextView avatarInitialText;
    private SharedPreferences pref;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Turn screen on and display over lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }

        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED   |
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON     |
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON     |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );

        setContentView(R.layout.activity_incoming_call);

        // Pause background voice detection during call so microphone is clear
        Intent pauseIntent = new Intent(this, VoiceService.class);
        pauseIntent.putExtra("pause_for_call", true);
        startService(pauseIntent);

        pref = getSharedPreferences("SafeCall", MODE_PRIVATE);
        String name = pref.getString("name", "Emergency Contact");
        String phone = pref.getString("contact", "00000 00000");

        nameView = findViewById(R.id.incomingName);
        labelView = findViewById(R.id.incomingLabel);
        avatarInitialText = findViewById(R.id.avatarInitialText);

        updateCallerDisplay(name, "Mobile " + phone);

        setupPersonaChips();
        playRingtone();
        startVibration();

        // Accept and Decline Buttons
        View acceptBtn = findViewById(R.id.acceptBtn);
        if (acceptBtn != null) {
            acceptBtn.setOnClickListener(v -> acceptCall());
        }

        View rejectBtn = findViewById(R.id.rejectBtn);
        if (rejectBtn != null) {
            rejectBtn.setOnClickListener(v -> rejectCall());
        }

        View bottomSwipePill = findViewById(R.id.bottomSwipePill);
        if (bottomSwipePill != null) {
            bottomSwipePill.setOnTouchListener(new View.OnTouchListener() {
                private float startX;
                private static final int SWIPE_THRESHOLD = 120;

                @Override
                public boolean onTouch(View v, android.view.MotionEvent event) {
                    switch (event.getAction()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            startX = event.getX();
                            return true;
                        case android.view.MotionEvent.ACTION_UP:
                            float endX = event.getX();
                            float diffX = endX - startX;
                            if (diffX > SWIPE_THRESHOLD) {
                                acceptCall();
                            } else if (diffX < -SWIPE_THRESHOLD) {
                                rejectCall();
                            }
                            return true;
                    }
                    return false;
                }
            });
        }
    }

    private void setupPersonaChips() {
        View chipMom = findViewById(R.id.chipMom);
        View chipDad = findViewById(R.id.chipDad);
        View chipPolice = findViewById(R.id.chipPolice);
        View chipUber = findViewById(R.id.chipUber);
        View chipFriend = findViewById(R.id.chipFriend);

        if (chipMom != null) chipMom.setOnClickListener(v -> selectPersona("Mom", "Mobile +91 98765 43210"));
        if (chipDad != null) chipDad.setOnClickListener(v -> selectPersona("Dad", "Mobile +91 98765 12345"));
        if (chipPolice != null) chipPolice.setOnClickListener(v -> selectPersona("Police Dispatch 112", "Emergency Services"));
        if (chipUber != null) chipUber.setOnClickListener(v -> selectPersona("Uber Driver (Rajesh)", "Toyota Glanza • KA01MJ4321"));
        if (chipFriend != null) chipFriend.setOnClickListener(v -> selectPersona("Best Friend", "Mobile +91 99887 76655"));
    }

    private void selectPersona(String name, String label) {
        updateCallerDisplay(name, label);
        pref.edit().putString("active_caller_name", name).apply();
        Toast.makeText(this, "Selected Caller: " + name, Toast.LENGTH_SHORT).show();
    }

    private void updateCallerDisplay(String name, String label) {
        if (nameView != null) nameView.setText(name);
        if (labelView != null) labelView.setText(label);
        if (avatarInitialText != null && name != null && !name.isEmpty()) {
            // Get first character or emoji
            avatarInitialText.setText(String.valueOf(name.charAt(0)).toUpperCase());
        }
    }

    private void acceptCall() {
        stopRingtone();
        stopVibration();
        startActivity(new Intent(this, FakeCallActivity.class));
        finish();
    }

    private void rejectCall() {
        stopRingtone();
        stopVibration();
        // Resume background voice detection when call is declined
        Intent resumeIntent = new Intent(this, VoiceService.class);
        resumeIntent.putExtra("resume_after_call", true);
        startService(resumeIntent);

        Intent intent = new Intent(this, SosActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void playRingtone() {
        try {
            Uri ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            ringtonePlayer = new MediaPlayer();
            ringtonePlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            ringtonePlayer.setDataSource(this, ringtoneUri);
            ringtonePlayer.setLooping(true);
            ringtonePlayer.prepare();
            ringtonePlayer.start();
        } catch (Exception ignored) {}
    }

    private void stopRingtone() {
        if (ringtonePlayer != null) {
            try {
                if (ringtonePlayer.isPlaying()) ringtonePlayer.stop();
                ringtonePlayer.release();
            } catch (Exception ignored) {}
            ringtonePlayer = null;
        }
    }

    private void startVibration() {
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator != null && vibrator.hasVibrator()) {
            vibrator.vibrate(new long[]{0, 800, 600, 800, 600}, 0);
        }
    }

    private void stopVibration() {
        if (vibrator != null) { vibrator.cancel(); vibrator = null; }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopRingtone();
        stopVibration();
    }

    @Override
    public void onBackPressed() {
        // Block back — user must Accept or Reject
    }
}
