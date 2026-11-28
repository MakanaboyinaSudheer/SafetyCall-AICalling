package com.example.safetycall;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.TextView;
import android.widget.Toast;
import android.Manifest;
import android.content.pm.PackageManager;
import androidx.core.app.ActivityCompat;
import androidx.appcompat.app.AppCompatActivity;

public class FakeCallActivity extends AppCompatActivity {
    private ElevenLabsManager elevenLabsManager;
    private boolean isMuted = false;
    private boolean isSpeaker = false;
    private View keypadBtn;
    private View keypadLayout;
    private boolean keypadOpen = false;
    private View muteBtn;
    private View speakerBtn;
    public int secondsElapsed = 0;
    public Handler timerHandler;
    private Runnable timerRunnable;
    public TextView timerText;

    private boolean hasNotifiedCallEnded = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(128); // FLAG_KEEP_SCREEN_ON
        setContentView(R.layout.activity_fake_call);

        // Explicitly pause background emergency voice detection so mic is 100% free for ElevenLabs AI
        Intent pauseIntent = new Intent(this, VoiceService.class);
        pauseIntent.putExtra("pause_for_call", true);
        startService(pauseIntent);

        SharedPreferences pref = getSharedPreferences("SafeCall", MODE_PRIVATE);
        String name = pref.getString("active_caller_name", pref.getString("name", "Emergency Contact"));

        TextView nameView = findViewById(R.id.fakeCallName);
        if (nameView != null) {
            nameView.setText(name);
        }

        TextView avatarInitial = findViewById(R.id.fakeAvatarInitial);
        if (avatarInitial != null && name != null && !name.isEmpty()) {
            avatarInitial.setText(String.valueOf(name.charAt(0)).toUpperCase());
        }

        this.timerText = findViewById(R.id.callTimerText);
        this.muteBtn = findViewById(R.id.muteBtn);
        this.speakerBtn = findViewById(R.id.speakerBtn);
        this.keypadBtn = findViewById(R.id.keypadBtn);
        this.keypadLayout = findViewById(R.id.keypadLayout);

        startTimer();

        // Setup AI audio manager
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startElevenLabs();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 101);
        }

        View endBtn = findViewById(R.id.fakeEndCallBtn);
        if (endBtn != null) {
            endBtn.setOnClickListener(v -> endCall());
        }
        if (this.muteBtn != null) {
            this.muteBtn.setOnClickListener(this::toggleMute);
        }
        if (this.speakerBtn != null) {
            this.speakerBtn.setOnClickListener(this::toggleSpeaker);
        }
        if (this.keypadBtn != null) {
            this.keypadBtn.setOnClickListener(this::toggleKeypad);
        }
        
        View addCallBtn = findViewById(R.id.addCallBtn);
        if (addCallBtn != null) {
            addCallBtn.setOnClickListener(v -> Toast.makeText(this, "Add call is simulated", Toast.LENGTH_SHORT).show());
        }

        View videoCallBtn = findViewById(R.id.videoCallBtn);
        if (videoCallBtn != null) {
            videoCallBtn.setOnClickListener(v -> Toast.makeText(this, "FaceTime video is simulated", Toast.LENGTH_SHORT).show());
        }

        View moreBtn = findViewById(R.id.moreBtn);
        if (moreBtn != null) {
            moreBtn.setOnClickListener(v -> Toast.makeText(this, "More options: Press 1 on Keypad for SOS SMS", Toast.LENGTH_SHORT).show());
        }

        setupKeypad(pref);
    }

    private void notifyCallEnded() {
        if (!hasNotifiedCallEnded) {
            hasNotifiedCallEnded = true;
            Intent resumeIntent = new Intent(this, VoiceService.class);
            resumeIntent.putExtra("resume_after_call", true);
            startService(resumeIntent);
        }
    }

    private void toggleMute(View v) {
        this.isMuted = !this.isMuted;
        if (v instanceof android.widget.LinearLayout) {
            android.widget.FrameLayout frame = (android.widget.FrameLayout) ((android.widget.LinearLayout)v).getChildAt(0);
            android.widget.ImageView icon = (android.widget.ImageView) frame.getChildAt(0);
            frame.setBackgroundResource(this.isMuted ? R.drawable.pill_white : R.drawable.pill_dark);
            icon.setColorFilter(this.isMuted ? android.graphics.Color.parseColor("#1f1f1f") : android.graphics.Color.WHITE);
        }
        Toast.makeText(this, this.isMuted ? "Muted" : "Unmuted", Toast.LENGTH_SHORT).show();
    }

    private void toggleSpeaker(View v) {
        this.isSpeaker = !this.isSpeaker;
        if (v instanceof android.widget.LinearLayout) {
            android.widget.FrameLayout frame = (android.widget.FrameLayout) ((android.widget.LinearLayout)v).getChildAt(0);
            android.widget.ImageView icon = (android.widget.ImageView) frame.getChildAt(0);
            frame.setBackgroundResource(this.isSpeaker ? R.drawable.pill_white : R.drawable.pill_dark);
            icon.setColorFilter(this.isSpeaker ? android.graphics.Color.parseColor("#1f1f1f") : android.graphics.Color.WHITE);
        }
        Toast.makeText(this, this.isSpeaker ? "Speaker On" : "Speaker Off", Toast.LENGTH_SHORT).show();
    }

    private void toggleKeypad(View v) {
        this.keypadOpen = !this.keypadOpen;
        if (this.keypadLayout != null) {
            this.keypadLayout.setVisibility(this.keypadOpen ? View.VISIBLE : View.GONE);
        }
        if (v instanceof android.widget.LinearLayout) {
            android.widget.FrameLayout frame = (android.widget.FrameLayout) ((android.widget.LinearLayout)v).getChildAt(0);
            android.widget.ImageView icon = (android.widget.ImageView) frame.getChildAt(0);
            frame.setBackgroundResource(this.keypadOpen ? R.drawable.pill_white : R.drawable.pill_dark);
            icon.setColorFilter(this.keypadOpen ? android.graphics.Color.parseColor("#1f1f1f") : android.graphics.Color.WHITE);
        }
        if (this.keypadOpen) {
            Toast.makeText(this, "Press 1 = SOS alert  •  Press 2 = Send location", Toast.LENGTH_LONG).show();
        }
    }

    private void setupKeypad(SharedPreferences pref) {
        int[] ids = new int[]{R.id.key1, R.id.key2, R.id.key3, R.id.key4, R.id.key5, R.id.key6, R.id.key7, R.id.key8, R.id.key9, R.id.keyStar, R.id.key0, R.id.keyHash};
        for (int id : ids) {
            View key = findViewById(id);
            if (key != null) {
                key.setOnClickListener(v -> handleKeypadClick(pref, v));
            }
        }
    }

    private void handleKeypadClick(SharedPreferences pref, View v) {
        String tag = (String) v.getTag();
        if ("1".equals(tag)) {
            String phone = pref.getString("contact", "");
            String name = pref.getString("name", "your contact");
            if (!phone.isEmpty()) {
                SmsHelper.sendSMS(this, phone, "🚨 SOS ALERT: I am in danger! Please call the police and come help me immediately!");
                Toast.makeText(this, "🚨 SOS SMS sent to " + name, Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "No emergency contact saved!", Toast.LENGTH_SHORT).show();
            }
        } else if ("2".equals(tag)) {
            String phone2 = pref.getString("contact", "");
            String name2 = pref.getString("name", "your contact");
            String location = LocationHelper.getLocation(this);
            if (!phone2.isEmpty()) {
                SmsHelper.sendSMS(this, phone2, "📍 My current location: " + location);
                Toast.makeText(this, "📍 Location sent to " + name2, Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "No emergency contact saved!", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void startTimer() {
        this.timerHandler = new Handler(Looper.getMainLooper());
        this.timerRunnable = new Runnable() {
            @Override
            public void run() {
                secondsElapsed++;
                int m = secondsElapsed / 60;
                int s = secondsElapsed % 60;
                if (timerText != null) {
                    timerText.setText(String.format("%02d:%02d", m, s));
                }
                timerHandler.postDelayed(this, 1000);
            }
        };
        this.timerHandler.postDelayed(this.timerRunnable, 1000);
    }

    private void stopTimer() {
        if (this.timerHandler != null && this.timerRunnable != null) {
            this.timerHandler.removeCallbacks(this.timerRunnable);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startElevenLabs();
        }
    }

    private void startElevenLabs() {
        View avatar = findViewById(R.id.fakeAvatarCircle);
        elevenLabsManager = new ElevenLabsManager(this, isSpeaking -> {
            runOnUiThread(() -> {
                if (avatar != null) {
                    if (isSpeaking) {
                        ScaleAnimation scale = new ScaleAnimation(
                                1f, 1.15f, 1f, 1.15f,
                                Animation.RELATIVE_TO_SELF, 0.5f,
                                Animation.RELATIVE_TO_SELF, 0.5f);
                        scale.setDuration(400);
                        scale.setRepeatCount(Animation.INFINITE);
                        scale.setRepeatMode(Animation.REVERSE);
                        avatar.startAnimation(scale);
                    } else {
                        avatar.clearAnimation();
                    }
                }
            });
        });
        elevenLabsManager.start();
    }

    private void endCall() {
        stopTimer();
        if (elevenLabsManager != null) {
            elevenLabsManager.stop();
        }
        notifyCallEnded();
        Intent intent = new Intent(this, SosActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopTimer();
        if (elevenLabsManager != null) {
            elevenLabsManager.stop();
        }
        notifyCallEnded();
    }

    @Override
    public void onBackPressed() {
        Toast.makeText(this, "Press End Call to hang up", Toast.LENGTH_SHORT).show();
    }
}
