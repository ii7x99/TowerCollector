/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.broadcast;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.core.content.IntentCompat;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.Set;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.CollectorService;
import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.providers.preferences.PreferencesProvider;
import timber.log.Timber;

/**
 * Starts collecting when the phone connects to one of the selected (car) Bluetooth devices
 * and stops it shortly after the device disconnects - but only if the car started that session.
 */
public class CarBluetoothReceiver extends BroadcastReceiver {

    private static final String STOP_WORK_NAME = "car_auto_collect_stop";
    // short Bluetooth drops (e.g. engine start/stop) should not end the session
    private static final long STOP_DELAY_SECONDS = 60;

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!BluetoothDevice.ACTION_ACL_CONNECTED.equals(action) && !BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action))
            return;
        PreferencesProvider prefs = MyApplication.getPreferencesProvider();
        if (!prefs.isCarAutoCollectEnabled())
            return;
        String address = getAddress(intent);
        Set<String> carDevices = prefs.getCarAutoCollectDevices();
        if (address == null || !carDevices.contains(address)) {
            Timber.d("onReceive(): Ignoring %s for device that is not a selected car", action);
            return;
        }

        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            Timber.d("onReceive(): Car connected");
            // reconnected within the grace period - keep the current session
            WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(STOP_WORK_NAME);
            if (!MyApplication.isBackgroundTaskRunning(CollectorService.class)) {
                new ExternalBroadcastReceiver().startCollectorServiceFromCar(context);
            }
        } else {
            Timber.d("onReceive(): Car disconnected, stopping in %s s if it started the collector", STOP_DELAY_SECONDS);
            OneTimeWorkRequest stopRequest = new OneTimeWorkRequest.Builder(StopWorker.class)
                    .setInitialDelay(STOP_DELAY_SECONDS, TimeUnit.SECONDS)
                    .build();
            WorkManager.getInstance(context.getApplicationContext())
                    .enqueueUniqueWork(STOP_WORK_NAME, ExistingWorkPolicy.REPLACE, stopRequest);
        }
    }

    private static String getAddress(Intent intent) {
        try {
            BluetoothDevice device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
            return device != null ? device.getAddress() : null;
        } catch (SecurityException ex) {
            Timber.w(ex, "getAddress(): Missing Bluetooth permission");
            return null;
        }
    }

    public static class StopWorker extends Worker {

        public StopWorker(@NonNull Context context, @NonNull WorkerParameters params) {
            super(context, params);
        }

        @NonNull
        @Override
        public Result doWork() {
            PreferencesProvider prefs = MyApplication.getPreferencesProvider();
            if (prefs.isCollectorStartedByCar() && MyApplication.isBackgroundTaskRunning(CollectorService.class)) {
                Timber.d("doWork(): Stopping collector started by car");
                // stopping triggers the final auto upload when that is enabled
                ExternalBroadcastReceiver.stopCollectorService(getApplicationContext());
            } else {
                Timber.d("doWork(): Collector not started by car or not running, leaving it alone");
            }
            return Result.success();
        }
    }
}
