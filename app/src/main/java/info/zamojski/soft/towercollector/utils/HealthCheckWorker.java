/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.utils;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.MainActivity;
import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import timber.log.Timber;

/**
 * Periodically checks collection health in the background and posts a notification if something
 * would silently stop or weaken collection, so the user finds out without opening the app.
 */
public class HealthCheckWorker extends Worker {

    public static final String WORKER_TAG = "HEALTH_CHECK";
    private static final String UNIQUE = "health_check_periodic";
    private static final int NOTIFICATION_ID = 'H';

    public HealthCheckWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static void schedule(Context context, boolean enabled) {
        WorkManager wm = WorkManager.getInstance(context.getApplicationContext());
        if (!enabled) {
            wm.cancelUniqueWork(UNIQUE);
            return;
        }
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(HealthCheckWorker.class, 12, TimeUnit.HOURS)
                .addTag(WORKER_TAG)
                .build();
        wm.enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            if (!HealthChecker.isEnabled())
                return Result.success();
            List<String> issues = HealthChecker.check(getApplicationContext());
            NotificationManagerCompat nm = NotificationManagerCompat.from(getApplicationContext());
            if (issues.isEmpty()) {
                nm.cancel(NOTIFICATION_ID);
                return Result.success();
            }
            if (!nm.areNotificationsEnabled())
                return Result.success();
            String text = android.text.TextUtils.join("\n", issues);
            Context context = getApplicationContext();
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
                manager.createNotificationChannel(new NotificationChannel(NotificationHelperBase.OTHER_NOTIFICATION_CHANNEL_ID,
                        context.getString(R.string.other_notification_channel_name), NotificationManager.IMPORTANCE_DEFAULT));
            }
            Intent openIntent = new Intent(context, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pendingIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, openIntent, flags);
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, NotificationHelperBase.OTHER_NOTIFICATION_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(context.getResources().getColor(R.color.ic_notification_background_color))
                    .setContentTitle(context.getString(R.string.health_notification_title))
                    .setContentText(context.getString(R.string.health_notification_text, issues.size()))
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS);
            try {
                nm.notify(NOTIFICATION_ID, builder.build());
            } catch (SecurityException ex) {
                Timber.w(ex, "doWork(): Notification permission missing");
            }
            return Result.success();
        } catch (Exception ex) {
            Timber.e(ex, "doWork(): Health check failed");
            return Result.failure();
        }
    }
}
