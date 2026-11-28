package com.example.safetycall;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class RegisterContactActivity extends AppCompatActivity {
    EditText nameField;
    EditText phoneField;
    Button skipBtn;
    Button submitBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        this.nameField = (EditText) findViewById(R.id.contactName);
        this.phoneField = (EditText) findViewById(R.id.contactPhone);
        this.submitBtn = (Button) findViewById(R.id.submitBtn);
        SharedPreferences pref = getSharedPreferences("SafeCall", 0);
        String savedName = pref.getString("name", "");
        String savedPhone = pref.getString("contact", "");
        if (!savedName.isEmpty()) {
            this.nameField.setText(savedName);
        }
        if (!savedPhone.isEmpty()) {
            this.phoneField.setText(savedPhone);
        }
        if (!savedName.isEmpty() && !savedPhone.isEmpty()) {
            this.submitBtn.setText("Continue with " + savedName);
        }
        this.submitBtn.setOnClickListener(v -> handleSubmit(pref, v));
    }

    private void handleSubmit(SharedPreferences pref, View v) {
        String name = this.nameField.getText().toString().trim();
        String phone = this.phoneField.getText().toString().trim();
        if (TextUtils.isEmpty(name)) {
            this.nameField.setError("Please enter the contact's name");
            this.nameField.requestFocus();
        } else if (TextUtils.isEmpty(phone)) {
            this.phoneField.setError("Please enter a phone number");
            this.phoneField.requestFocus();
        } else if (!phone.matches("^[+]?[0-9]{10,13}$")) {
            this.phoneField.setError("Enter a valid phone number (10–13 digits)");
            this.phoneField.requestFocus();
            Toast.makeText(this, "Format: 9876543210 or +919876543210", Toast.LENGTH_LONG).show();
        } else {
            pref.edit().putString("contact", phone).putString("name", name).apply();
            Toast.makeText(this, name + " saved as emergency contact ✅", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, SosActivity.class));
            finish();
        }
    }
}
