/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.utils;

import android.Manifest;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

import androidx.core.app.NotificationManagerCompat;

import java.util.ArrayList;
import java.util.List;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;

/**
 * Checks for conditions that would silently stop or weaken collection or upload - things that
 * Android can change behind the user's back (a revoked permission, battery optimization creeping
 * back, location switched off) or a misconfiguration (no upload key, uploads piling up).
 */
public final class HealthChecker {

    // uploads are probably not keeping up beyond this many pending measurements
    private static final int PENDING_UPLOAD_WARN_THRESHOLD = 10000;

    private HealthChecker() {
    }

    /**
     * @return human-readable warnings, empty when everything needed for collection is in order
     */
    public static List<String> check(Context context) {
        List<String> issues = new ArrayList<>();
        MyApplication app = (MyApplication) context.getApplicationContext();
        boolean backgroundStart = MyApplication.getPreferencesProvider().getStartCollectorAtBoot()
                || MyApplication.getPreferencesProvider().isCarAutoCollectEnabled();

        if (!PermissionUtils.hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)) {
            issues.add(context.getString(R.string.health_location_permission));
        } else if (GpsUtils.isBackgroundLocationAware() && backgroundStart
                && !PermissionUtils.hasPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            issues.add(context.getString(R.string.health_background_location));
        }

        if (!GpsUtils.isGpsEnabled(context)) {
            issues.add(context.getString(R.string.health_location_off));
        }

        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            issues.add(context.getString(R.string.health_notifications_off));
        }

        if (backgroundStart) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(context.getPackageName())) {
                issues.add(context.getString(R.string.health_battery_optimization));
            }
        }

        boolean autoUpload = MyApplication.getPreferencesProvider().isAutoUploadWhileCollectingEnabled();
        if (autoUpload) {
            boolean ocid = MyApplication.getPreferencesProvider().isOpenCellIdUploadEnabled();
            if (ocid && !MyApplication.getPreferencesProvider().isUseSharedOpenCellIdApiKeyEnabled()) {
                String key = OpenCellIdUtils.getApiKey();
                if (key == null || !OpenCellIdUtils.isApiKeyValid(key))
                    issues.add(context.getString(R.string.health_no_upload_key));
            }
            try {
                int pending = info.zamojski.soft.towercollector.dao.MeasurementsDatabase.getInstance(app)
                        .getPendingUploadCount(ocid,
                                MyApplication.getPreferencesProvider().isMlsUploadEnabled(),
                                MyApplication.getPreferencesProvider().isT0stUploadEnabled());
                if (pending > PENDING_UPLOAD_WARN_THRESHOLD)
                    issues.add(context.getString(R.string.health_uploads_behind, pending));
            } catch (Exception ignored) {
            }
        }

        return issues;
    }

    public static boolean isEnabled() {
        return MyApplication.getPreferencesProvider().isHealthCheckEnabled();
    }
}
