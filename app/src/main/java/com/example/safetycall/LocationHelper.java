package com.example.safetycall;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.util.Log;

public class LocationHelper {
    private static final String TAG = "LocationHelper";

    public static String getLocation(Context context) {
        LocationManager locationManager = (LocationManager) context.getSystemService("location");
        if (locationManager == null) {
            Log.e(TAG, "LocationManager is null");
            return "Location unavailable";
        }
        Location bestLocation = null;
        for (String provider : new String[]{"gps", "network", "passive"}) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    Location loc = locationManager.getLastKnownLocation(provider);
                    if (loc != null) {
                        if (bestLocation == null || loc.getTime() > bestLocation.getTime()) {
                            bestLocation = loc;
                            Log.d(TAG, "Better location from " + provider + ": " + loc.getLatitude() + ", " + loc.getLongitude());
                        }
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error getting location from " + provider, e);
            }
        }
        if (bestLocation != null) {
            double lat = bestLocation.getLatitude();
            double lon = bestLocation.getLongitude();
            Log.d(TAG, "Final location: " + lat + ", " + lon);
            return "https://maps.google.com/?q=" + lat + "," + lon;
        }
        Log.w(TAG, "No location available from any provider");
        return "Location unavailable — please enable location services";
    }
}
