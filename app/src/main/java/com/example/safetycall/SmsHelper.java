package com.example.safetycall;

import android.app.PendingIntent;
import android.content.Context;
import android.telephony.SmsManager;
import android.util.Log;
import android.widget.Toast;
import java.util.ArrayList;

public class SmsHelper {
    private static final String TAG = "SmsHelper";

    public static void sendSMS(Context context, String phone, String message) {
        Exception e;
        ArrayList<String> parts;
        String phone2;
        if (phone == null) {
            String phone3 = message;
        } else if (phone.trim().isEmpty()) {
            String str = phone;
            String phone4 = message;
        } else {
            if (message == null) {
                String phone5 = message;
            } else if (message.trim().isEmpty()) {
                String str2 = phone;
                String phone6 = message;
            } else {
                try {
                    SmsManager smsManager = SmsManager.getDefault();
                    ArrayList<String> parts2 = smsManager.divideMessage(message);
                    if (parts2.size() == 1) {
                        phone2 = phone;
                        String message2 = message;
                        try {
                            smsManager.sendTextMessage(phone2, (String) null, message2, (PendingIntent) null, (PendingIntent) null);
                            String str3 = message2;
                            parts = parts2;
                        } catch (Exception e2) {
                            String str4 = message2;
                            e = e2;
                            Log.e(TAG, "Failed to send SMS: " + e.getMessage(), e);
                            Toast.makeText(context, "❌ SMS failed: " + e.getMessage(), 1).show();
                            return;
                        }
                    } else {
                        phone2 = phone;
                        String phone7 = message;
                        parts = parts2;
                        try {
                            smsManager.sendMultipartTextMessage(phone2, (String) null, parts, (ArrayList) null, (ArrayList) null);
                        } catch (Exception e3) {
                            e = e3;
                            Log.e(TAG, "Failed to send SMS: " + e.getMessage(), e);
                            Toast.makeText(context, "❌ SMS failed: " + e.getMessage(), 1).show();
                            return;
                        }
                    }
                    Log.d(TAG, "Emergency SMS sent to " + phone2 + " (" + parts.size() + " part(s))");
                    Toast.makeText(context, "✅ Emergency SMS sent", 1).show();
                    return;
                } catch (Exception e4) {
                    String str5 = phone;
                    String phone8 = message;
                    e = e4;
                    Log.e(TAG, "Failed to send SMS: " + e.getMessage(), e);
                    Toast.makeText(context, "❌ SMS failed: " + e.getMessage(), 1).show();
                    return;
                }
            }
            Log.e(TAG, "Cannot send SMS — message is empty");
            return;
        }
        Log.e(TAG, "Cannot send SMS — phone number is empty");
        Toast.makeText(context, "No emergency contact number saved!", 1).show();
    }
}
