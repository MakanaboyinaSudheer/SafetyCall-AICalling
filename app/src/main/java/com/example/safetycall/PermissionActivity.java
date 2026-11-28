package com.example.safetycall;

import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

public class PermissionActivity extends AppCompatActivity {
    private static final int REQUEST_CODE_OVERLAY = 2;
    private static final int REQUEST_CODE_PERMS = 1;
    private static final String[] REQUIRED_PERMISSIONS = {
            "android.permission.SEND_SMS", 
            "android.permission.RECORD_AUDIO", 
            "android.permission.ACCESS_FINE_LOCATION", 
            "android.permission.READ_PHONE_STATE"
    };
    private Button nextBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_permission);
        this.nextBtn = (Button) findViewById(R.id.nextBtn);
        this.nextBtn.setEnabled(false);
        this.nextBtn.setAlpha(0.5f);
        
        if (allPermissionsGranted()) {
            checkOverlay();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMS);
        }
        
        this.nextBtn.setOnClickListener(v -> handleNextClick(v));
    }

    private void handleNextClick(View v) {
        if (!allPermissionsGranted()) {
            Toast.makeText(this, "Please grant all permissions", Toast.LENGTH_SHORT).show();
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMS);
        } else if (!hasOverlay()) {
            showOverlayDialog();
        } else {
            proceed();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (allPermissionsGranted() && hasOverlay()) {
            enableNext();
        } else if (allPermissionsGranted() && !hasOverlay()) {
            Toast.makeText(this, "⚠️ Please enable 'Draw over other apps' for SafeCall", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQUEST_CODE_PERMS) {
            if (allPermissionsGranted()) {
                checkOverlay();
            } else {
                Toast.makeText(this, "SafeCall needs all permissions to protect you.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean hasOverlay() {
        return Settings.canDrawOverlays(this);
    }

    private void checkOverlay() {
        if (hasOverlay()) {
            enableNext();
        } else {
            showOverlayDialog();
        }
    }

    private void showOverlayDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Required: Draw over other apps")
                .setMessage("SafeCall needs this permission to work when your screen is off or your phone is locked.\n\nWithout it, voice detection (saying 'HELP') cannot trigger the emergency call while the screen is off.\n\nTap Open Settings → find SafeCall → turn it ON → come back here.")
                .setPositiveButton("Open Settings", (d, w) -> {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
                    startActivityForResult(intent, REQUEST_CODE_OVERLAY);
                })
                .setCancelable(false)
                .show();
    }

    private void proceed() {
        startActivity(new Intent(this, RegisterContactActivity.class));
    }

    private boolean allPermissionsGranted() {
        for (String p : REQUIRED_PERMISSIONS) {
            if (ActivityCompat.checkSelfPermission(this, p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void enableNext() {
        this.nextBtn.setEnabled(true);
        this.nextBtn.setAlpha(1.0f);
        Toast.makeText(this, "All permissions granted ✅", Toast.LENGTH_SHORT).show();
    }
}
