/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.collector;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import info.zamojski.soft.towercollector.enums.NetworkGroup;
import info.zamojski.soft.towercollector.events.MeasurementSavedEvent;
import info.zamojski.soft.towercollector.model.Cell;
import info.zamojski.soft.towercollector.utils.NotificationHelperBase;
import timber.log.Timber;

/**
 * The phone only reports cells of the network generation it's currently using, so cells of the
 * other generations go unrecorded. While collecting, this reminds you to switch network mode after
 * your readings have stayed on one generation for the configured time.
 * Readings only happen while moving, so there are no reminders while parked.
 */
public class NetworkModeReminder extends NotificationHelperBase {

    private static final int NOTIFICATION_ID = 'N';

    private final Context context;
    private NetworkGroup currentGroup;
    private long currentGroupSince;
    private boolean started;

    public NetworkModeReminder(Context context) {
        this.context = context.getApplicationContext();
    }

    public synchronized void start() {
        if (started)
            return;
        started = true;
        currentGroup = null;
        EventBus.getDefault().register(this);
    }

    public synchronized void stop() {
        if (!started)
            return;
        started = false;
        EventBus.getDefault().unregister(this);
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }

    @Subscribe(threadMode = ThreadMode.BACKGROUND)
    public void onEvent(MeasurementSavedEvent event) {
        List<Cell> mainCells = event.getMeasurement().getMainCells();
        if (mainCells.isEmpty())
            return;
        onReading(mainCells.get(0).getNetworkType(), System.currentTimeMillis());
    }

    private synchronized void onReading(NetworkGroup group, long now) {
        if (group != currentGroup) {
            Timber.d("onReading(): Network changed %s -> %s", currentGroup, group);
            if (currentGroup != null) {
                // user switched - the reminder did its job
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
            }
            currentGroup = group;
            currentGroupSince = now;
            return;
        }
        int intervalMinutes = MyApplication.getPreferencesProvider().getNetworkModeReminderIntervalMinutes();
        if (intervalMinutes <= 0)
            return;
        long elapsedMinutes = TimeUnit.MILLISECONDS.toMinutes(now - currentGroupSince);
        if (elapsedMinutes >= intervalMinutes) {
            showReminder(group, elapsedMinutes);
            currentGroupSince = now; // next reminder after another full interval
        }
    }

    private void showReminder(NetworkGroup group, long minutes) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled())
            return;
        String current = label(group);
        String message;
        if (group == NetworkGroup.Nr) {
            message = context.getString(R.string.network_mode_reminder_from_5g, current, minutes);
        } else if (group == NetworkGroup.Lte) {
            message = context.getString(R.string.network_mode_reminder_from_4g, current, minutes);
        } else {
            message = context.getString(R.string.network_mode_reminder_from_legacy, current, minutes);
        }
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (isUsingNotificationChannel() && manager != null) {
            createChannel(manager);
        }
        Intent settings = new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS);
        settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, settings,
                getImmutablePendingIntentFlags(PendingIntent.FLAG_UPDATE_CURRENT));
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, OTHER_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getResources().getColor(R.color.ic_notification_background_color))
                .setContentTitle(context.getString(R.string.network_mode_reminder_title))
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setCategory(NotificationCompat.CATEGORY_REMINDER);
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ex) {
            Timber.w(ex, "showReminder(): Notification permission missing");
        }
    }

    private void createChannel(NotificationManager manager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(OTHER_NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.other_notification_channel_name), NotificationManager.IMPORTANCE_DEFAULT);
            manager.createNotificationChannel(channel);
        }
    }

    private static String label(NetworkGroup group) {
        switch (group) {
            case Gsm:
                return "2G";
            case Wcdma:
            case Tdscdma:
                return "3G";
            case Lte:
                return "4G";
            case Nr:
                return "5G";
            case Cdma:
                return "CDMA";
            default:
                return "?";
        }
    }
}
