/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.files;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.files.formatters.csv.CsvExportFormatter;
import info.zamojski.soft.towercollector.model.Measurement;
import timber.log.Timber;

/**
 * Writes a full CSV snapshot of the measurements database to the app's own external files
 * directory, so a wipe, crash or lost upload never costs the research dataset. Runs on a daily
 * schedule (when enabled) and on demand, keeping the most recent {@link #KEEP_BACKUPS} files.
 * Uses the app's standard export CSV format, independent of the SAF export location.
 */
public class BackupWorker extends Worker {

    public static final String WORKER_TAG = "DATABASE_BACKUP";
    public static final String OUTPUT_MESSAGE = "message";
    public static final String OUTPUT_PATH = "path";

    private static final String UNIQUE_PERIODIC = "database_backup_periodic";
    private static final String BACKUP_DIR = "backups";
    private static final int KEEP_BACKUPS = 5;
    private static final int PAGE = 400;

    public BackupWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static void schedule(Context context, boolean enabled) {
        WorkManager wm = WorkManager.getInstance(context.getApplicationContext());
        if (!enabled) {
            wm.cancelUniqueWork(UNIQUE_PERIODIC);
            return;
        }
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(BackupWorker.class, 1, TimeUnit.DAYS)
                .addTag(WORKER_TAG)
                .build();
        wm.enqueueUniquePeriodicWork(UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request);
    }

    public static File getBackupDir(Context context) {
        File dir = new File(context.getExternalFilesDir(null), BACKUP_DIR);
        if (!dir.exists())
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        return dir;
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            File dir = getBackupDir(getApplicationContext());
            String name = "towercollector-backup-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".csv";
            File file = new File(dir, name);
            int written = writeCsv(file);
            if (written == 0 && file.exists())
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            pruneOldBackups(dir);
            MyApplication.getPreferencesProvider().setLastBackup(System.currentTimeMillis(), written);
            Timber.d("doWork(): Backed up %s measurements to %s", written, file.getAbsolutePath());
            Data output = new Data.Builder()
                    .putString(OUTPUT_MESSAGE, String.format(Locale.getDefault(), "Backed up %,d measurements", written))
                    .putString(OUTPUT_PATH, file.getAbsolutePath())
                    .build();
            return Result.success(output);
        } catch (Exception ex) {
            Timber.e(ex, "doWork(): Backup failed");
            return Result.failure(new Data.Builder().putString(OUTPUT_MESSAGE, "Backup failed: " + ex.getMessage()).build());
        }
    }

    private int writeCsv(File file) throws Exception {
        CsvExportFormatter formatter = new CsvExportFormatter();
        int total = 0;
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            writer.write(formatter.formatHeader());
            int offset = 0;
            while (true) {
                if (isStopped())
                    break;
                List<Measurement> part = MeasurementsDatabase.getInstance(MyApplication.getApplication())
                        .getMeasurementsPartIncludingPartiallyUploaded(offset, PAGE);
                if (part.isEmpty())
                    break;
                for (Measurement m : part)
                    writer.write(formatter.formatEntry(m));
                total += part.size();
                offset += PAGE;
            }
            writer.flush();
        }
        return total;
    }

    private void pruneOldBackups(File dir) {
        File[] files = dir.listFiles((d, n) -> n.startsWith("towercollector-backup-") && n.endsWith(".csv"));
        if (files == null || files.length <= KEEP_BACKUPS)
            return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = KEEP_BACKUPS; i < files.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }
}
