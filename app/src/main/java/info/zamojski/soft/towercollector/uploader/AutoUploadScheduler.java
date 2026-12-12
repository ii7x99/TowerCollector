/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.uploader;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.analytics.IntentSource;
import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.model.Statistics;
import info.zamojski.soft.towercollector.providers.preferences.PreferencesProvider;
import timber.log.Timber;

/**
 * Uploads collected measurements in the background while the collector keeps running.
 * <p>
 * Driven by {@link info.zamojski.soft.towercollector.CollectorService}: {@link #start()} when
 * collection starts and {@link #stop(boolean)} when it stops. Settings are re-read on every tick,
 * so changing them in preferences takes effect without restarting the collector.
 */
public class AutoUploadScheduler {

    public static final String WORKER_TAG = "AUTO_UPLOADER_WORKER";

    private static final String PERIODIC_WORK_NAME = "auto_upload_periodic";
    private static final String FINAL_WORK_NAME = "auto_upload_final";
    private static final long TICK_MILLIS = TimeUnit.MINUTES.toMillis(1);

    private Timer timer;
    private long lastEnqueueTime;

    public synchronized void start() {
        if (timer != null)
            return;
        Timber.d("start(): Starting auto upload scheduler");
        lastEnqueueTime = System.currentTimeMillis();
        timer = new Timer("AutoUploadScheduler", true);
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                onTick();
            }
        }, TICK_MILLIS, TICK_MILLIS);
    }

    /**
     * @param uploadRemaining when true, queues one last upload so nothing collected in the final
     *                        interval is left behind (runs as soon as network is available)
     */
    public synchronized void stop(boolean uploadRemaining) {
        Timber.d("stop(): Stopping auto upload scheduler, upload remaining = %s", uploadRemaining);
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        if (uploadRemaining) {
            new Thread(() -> enqueueIfNeeded(true), "AutoUploadFinal").start();
        }
    }

    private void onTick() {
        PreferencesProvider prefs = MyApplication.getPreferencesProvider();
        if (!prefs.isAutoUploadWhileCollectingEnabled())
            return;
        long intervalMillis = TimeUnit.MINUTES.toMillis(prefs.getAutoUploadIntervalMinutes());
        long now = System.currentTimeMillis();
        if (now - lastEnqueueTime < intervalMillis)
            return;
        lastEnqueueTime = now;
        enqueueIfNeeded(false);
    }

    private static void enqueueIfNeeded(boolean isFinal) {
        try {
            PreferencesProvider prefs = MyApplication.getPreferencesProvider();
            if (!prefs.isAutoUploadWhileCollectingEnabled())
                return;
            boolean ocid = prefs.isOpenCellIdUploadEnabled();
            boolean mls = prefs.isMlsUploadEnabled();
            boolean t0st = prefs.isT0stUploadEnabled();
            if (!ocid && !mls && !t0st) {
                Timber.d("enqueueIfNeeded(): All upload targets disabled, skipping");
                return;
            }
            Statistics stats = MeasurementsDatabase.getInstance(MyApplication.getApplication()).getMeasurementsStatistics();
            int pending = (ocid ? stats.getToUploadOcid() : 0)
                    + (mls ? stats.getToUploadMls() : 0)
                    + (t0st ? stats.getToUploadT0st() : 0);
            if (pending <= 0) {
                Timber.d("enqueueIfNeeded(): Nothing new to upload");
                return;
            }

            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(prefs.isAutoUploadWifiOnlyEnabled() ? NetworkType.UNMETERED : NetworkType.CONNECTED)
                    .build();
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(UploaderWorker.class)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
                    .setInputData(new Data.Builder()
                            .putBoolean(UploaderWorker.INTENT_KEY_UPLOAD_TO_OCID, ocid)
                            .putBoolean(UploaderWorker.INTENT_KEY_UPLOAD_TO_OCID_SHARED, prefs.isUseSharedOpenCellIdApiKeyEnabled())
                            .putBoolean(UploaderWorker.INTENT_KEY_UPLOAD_TO_MLS, mls)
                            .putBoolean(UploaderWorker.INTENT_KEY_UPLOAD_TO_CUSTOM_MLS, prefs.isCustomMlsUploadEnabled())
                            .putBoolean(UploaderWorker.INTENT_KEY_UPLOAD_TO_T0ST, t0st)
                            .putBoolean(UploaderWorker.INTENT_KEY_UPLOAD_TRY_REUPLOAD, prefs.isReuploadIfUploadFailsEnabled())
                            .putBoolean(UploaderWorker.INTENT_KEY_AUTO_UPLOAD, true)
                            .putString(UploaderWorker.INTENT_KEY_START_INTENT_SOURCE, IntentSource.Application.name())
                            .build())
                    // separate tag so the main window doesn't pop progress/result dialogs for automatic uploads
                    .addTag(WORKER_TAG)
                    .build();
            // periodic: KEEP so uploads don't pile up while offline; final: REPLACE so the latest data is included
            WorkManager.getInstance(MyApplication.getApplication()).enqueueUniqueWork(
                    isFinal ? FINAL_WORK_NAME : PERIODIC_WORK_NAME,
                    isFinal ? ExistingWorkPolicy.REPLACE : ExistingWorkPolicy.KEEP,
                    request);
            Timber.d("enqueueIfNeeded(): Queued auto upload of %s pending measurements (final = %s)", pending, isFinal);
        } catch (Exception ex) {
            Timber.e(ex, "enqueueIfNeeded(): Failed to queue auto upload");
        }
    }
}
