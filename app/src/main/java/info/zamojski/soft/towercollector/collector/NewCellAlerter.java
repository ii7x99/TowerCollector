/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.collector;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteStatement;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.HashSet;
import java.util.Set;

import info.zamojski.soft.towercollector.MainActivity;
import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import info.zamojski.soft.towercollector.events.MeasurementSavedEvent;
import info.zamojski.soft.towercollector.map.OcidCellsDatabase;
import info.zamojski.soft.towercollector.model.Cell;
import info.zamojski.soft.towercollector.utils.NotificationHelperBase;
import timber.log.Timber;

/**
 * While collecting, alerts the first time a serving cell is seen that OpenCelliD doesn't have yet
 * (a buzz and an updated "new cells this session" notification), so the user knows which roads
 * actually add data. Needs the gap map data to be downloaded; otherwise it stays silent.
 */
public class NewCellAlerter extends NotificationHelperBase {

    private static final int NOTIFICATION_ID = 'K';

    private static volatile int sessionNewCells = 0;

    private final Context context;
    private final Set<String> alertedThisSession = new HashSet<>();
    private Set<Integer> downloadedMccs;
    private SQLiteStatement containsQuery;
    private boolean started;

    public NewCellAlerter(Context context) {
        this.context = context.getApplicationContext();
    }

    public static int getSessionNewCells() {
        return sessionNewCells;
    }

    public synchronized void start() {
        if (started)
            return;
        started = true;
        sessionNewCells = 0;
        alertedThisSession.clear();
        downloadedMccs = OcidCellsDatabase.getInstance(context).getDownloadedMccs();
        containsQuery = null;
        EventBus.getDefault().register(this);
    }

    public synchronized void stop() {
        if (!started)
            return;
        started = false;
        EventBus.getDefault().unregister(this);
        if (containsQuery != null) {
            containsQuery.close();
            containsQuery = null;
        }
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }

    @Subscribe(threadMode = ThreadMode.BACKGROUND)
    public synchronized void onEvent(MeasurementSavedEvent event) {
        if (!started || !MyApplication.getPreferencesProvider().isNewCellAlertEnabled())
            return;
        if (downloadedMccs == null || downloadedMccs.isEmpty())
            return; // can't tell what's new without OpenCelliD data
        try {
            if (containsQuery == null)
                containsQuery = OcidCellsDatabase.getInstance(context).prepareContainsQuery();
            boolean foundNew = false;
            for (Cell cell : event.getMeasurement().getMainCells()) {
                if (!isValid(cell) || !downloadedMccs.contains(cell.getMcc()))
                    continue;
                String key = cell.getMcc() + ":" + cell.getMnc() + ":" + cell.getLac() + ":" + cell.getCid();
                if (alertedThisSession.contains(key))
                    continue;
                if (!OcidCellsDatabase.getInstance(context).containsCell(containsQuery, cell.getMcc(), cell.getMnc(), cell.getLac(), cell.getCid())) {
                    alertedThisSession.add(key);
                    sessionNewCells++;
                    foundNew = true;
                }
            }
            if (foundNew) {
                Timber.d("onEvent(): New cell(s), session total %s", sessionNewCells);
                vibrate();
                showNotification();
            }
        } catch (Exception ex) {
            Timber.w(ex, "onEvent(): New cell check failed");
        }
    }

    private void vibrate() {
        if (!MyApplication.getPreferencesProvider().isNewCellAlertVibrateEnabled())
            return;
        try {
            Vibrator vibrator;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vibrator = vm != null ? vm.getDefaultVibrator() : null;
            } else {
                vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator == null || !vibrator.hasVibrator())
                return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(120);
            }
        } catch (Exception ex) {
            Timber.w(ex, "vibrate(): Failed");
        }
    }

    private void showNotification() {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled())
            return;
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (isUsingNotificationChannel() && manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(OTHER_NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.other_notification_channel_name), NotificationManager.IMPORTANCE_LOW));
        }
        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, NOTIFICATION_ID, openIntent,
                getImmutablePendingIntentFlags(PendingIntent.FLAG_UPDATE_CURRENT));
        String text = context.getString(R.string.new_cell_alert_text, sessionNewCells);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, OTHER_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getResources().getColor(R.color.ic_notification_background_color))
                .setContentTitle(context.getString(R.string.new_cell_alert_title))
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_STATUS);
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
        } catch (SecurityException ex) {
            Timber.w(ex, "showNotification(): Notification permission missing");
        }
    }

    private static boolean isValid(Cell cell) {
        return cell.getMcc() != Cell.UNKNOWN_CID && cell.getMnc() != Cell.UNKNOWN_CID
                && cell.getLac() != Cell.UNKNOWN_CID
                && cell.getCid() != Cell.UNKNOWN_CID && cell.getCid() != Cell.UNKNOWN_CID_LONG;
    }
}
