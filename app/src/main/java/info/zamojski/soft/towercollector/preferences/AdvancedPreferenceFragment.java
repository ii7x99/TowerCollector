/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.preferences;

import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import android.text.format.DateFormat;
import android.widget.Toast;

import java.io.File;
import java.util.Date;

import info.zamojski.soft.towercollector.files.BackupWorker;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import info.zamojski.soft.towercollector.BuildConfig;
import info.zamojski.soft.towercollector.CollectorService;
import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.dev.DatabaseOperations;
import info.zamojski.soft.towercollector.dev.PreferencesOperations;
import info.zamojski.soft.towercollector.utils.StorageUtils;
import info.zamojski.soft.towercollector.events.StorageUriPersistedEvent;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import timber.log.Timber;

public class AdvancedPreferenceFragment extends DialogEnabledPreferenceFragment implements OnSharedPreferenceChangeListener {

    private ListPreference collectorApiVersionPreference;
    private ListPreference fileLoggingLevelPreference;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_advanced);

        collectorApiVersionPreference = findPreference(getString(R.string.preferences_collector_api_version_key));
        fileLoggingLevelPreference = findPreference(getString(R.string.preferences_file_logging_level_key));

        setupApiVersionDialog();
        setupErrorReportingAvailability();
        setupDatabaseImport();
        setupDatabaseExport();
        setupPreferencesImport();
        setupPreferencesExport();
        setupBackup();
    }

    private static final int ACTION_IMPORT_DATABASE = 1;
    private static final int ACTION_EXPORT_DATABASE = 2;
    private static final int ACTION_IMPORT_PREFERENCES = 3;

    private void setupDatabaseImport() {
        showConfirmationDialog(R.string.preferences_import_database_key, R.string.unsafe_operation_warning_title,
                R.string.unsafe_operation_warning_message, ACTION_IMPORT_DATABASE);
    }

    private void setupDatabaseExport() {
        int measurementsToUploadCount = MeasurementsDatabase.getInstance(MyApplication.getApplication()).getAllLocationsCount(true);
        if (measurementsToUploadCount == 0) {
            showConfirmationDialog(R.string.preferences_export_database_key, R.string.preferences_export_database_overwrite_warning_title,
                    R.string.preferences_export_database_overwrite_warning_message, ACTION_EXPORT_DATABASE);
        } else {
            setupOnClick(R.string.preferences_export_database_key, new Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(Preference preference) {
                    exportDatabase();
                    return true;
                }
            });
        }
    }

    private void setupPreferencesImport() {
        showConfirmationDialog(R.string.preferences_import_preferences_key, R.string.unsafe_operation_warning_title,
                R.string.unsafe_operation_warning_message, ACTION_IMPORT_PREFERENCES);
    }

    private static final String UNIQUE_BACKUP_NOW = "database_backup_now";

    private void setupBackup() {
        SwitchPreferenceCompat enabled = findPreference(getString(R.string.preferences_database_backup_enabled_key));
        if (enabled != null) {
            enabled.setOnPreferenceChangeListener((preference, newValue) -> {
                BackupWorker.schedule(MyApplication.getApplication(), Boolean.TRUE.equals(newValue));
                return true;
            });
        }
        Preference backupNow = findPreference(getString(R.string.preferences_database_backup_now_key));
        if (backupNow == null)
            return;
        backupNow.setOnPreferenceClickListener(preference -> {
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(BackupWorker.class)
                    .addTag(BackupWorker.WORKER_TAG).build();
            WorkManager.getInstance(MyApplication.getApplication())
                    .enqueueUniqueWork(UNIQUE_BACKUP_NOW, ExistingWorkPolicy.KEEP, request);
            return true;
        });
        WorkManager.getInstance(MyApplication.getApplication())
                .getWorkInfosForUniqueWorkLiveData(UNIQUE_BACKUP_NOW)
                .observe(this, infos -> {
                    if (infos != null && !infos.isEmpty() && !infos.get(0).getState().isFinished()) {
                        backupNow.setEnabled(false);
                        backupNow.setSummary(R.string.preferences_database_backup_running);
                    } else {
                        backupNow.setEnabled(true);
                        if (infos != null && !infos.isEmpty()) {
                            WorkInfo info = infos.get(0);
                            String message = info.getOutputData().getString(BackupWorker.OUTPUT_MESSAGE);
                            if (message != null && info.getState() != WorkInfo.State.CANCELLED && !info.getId().equals(lastShownBackupId)) {
                                lastShownBackupId = info.getId();
                                Toast.makeText(MyApplication.getApplication(), message, Toast.LENGTH_LONG).show();
                            }
                        }
                        updateBackupSummary();
                    }
                });
        updateBackupSummary();
    }

    private java.util.UUID lastShownBackupId;

    private void updateBackupSummary() {
        Preference backupNow = findPreference(getString(R.string.preferences_database_backup_now_key));
        if (backupNow == null)
            return;
        long last = MyApplication.getPreferencesProvider().getLastBackupTime();
        if (last == 0) {
            backupNow.setSummary(R.string.preferences_database_backup_never);
            return;
        }
        int count = MyApplication.getPreferencesProvider().getLastBackupCount();
        String when = DateFormat.getDateFormat(MyApplication.getApplication()).format(new Date(last))
                + " " + DateFormat.getTimeFormat(MyApplication.getApplication()).format(new Date(last));
        File dir = BackupWorker.getBackupDir(MyApplication.getApplication());
        backupNow.setSummary(getString(R.string.preferences_database_backup_last, when, count)
                + "\n" + getString(R.string.preferences_database_backup_location, dir.getAbsolutePath()));
    }

    @Override
    public void onConfirmed(int actionId) {
        if (actionId == ACTION_IMPORT_DATABASE) {
            importDatabase();
        } else if (actionId == ACTION_EXPORT_DATABASE) {
            exportDatabase();
        } else if (actionId == ACTION_IMPORT_PREFERENCES) {
            importPreferences();
        }
    }

    private void setupPreferencesExport() {
        setupOnClick(R.string.preferences_export_preferences_key, new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                exportPreferences();
                return true;
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        PreferenceManager.getDefaultSharedPreferences(getActivity()).registerOnSharedPreferenceChangeListener(this);
        EventBus.getDefault().register(this);
        // set summaries
        setupListPreferenceSummary(collectorApiVersionPreference, R.string.preferences_collector_api_version_summary);
        setupListPreferenceSummary(fileLoggingLevelPreference, R.string.preferences_file_logging_level_summary);
    }

    @Override
    public void onPause() {
        super.onPause();
        PreferenceManager.getDefaultSharedPreferences(getActivity()).unregisterOnSharedPreferenceChangeListener(this);
        EventBus.getDefault().unregister(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (getString(R.string.preferences_collector_api_version_key).equals(key)) {
            String collectorApiVersionValue = collectorApiVersionPreference.getValue();
            CharSequence collectorApiVersionLabel = collectorApiVersionPreference.getEntry();
            Timber.d("onSharedPreferenceChanged(): User set api version = \"%s\"", collectorApiVersionValue);
            collectorApiVersionPreference.setSummary(formatValueString(R.string.preferences_collector_api_version_summary, collectorApiVersionLabel));
            if (MyApplication.isBackgroundTaskRunning(CollectorService.class)) {
                Toast.makeText(getActivity(), R.string.preferences_restart_collector, Toast.LENGTH_SHORT).show();
            }
        } else if (getString(R.string.preferences_file_logging_level_key).equals(key)) {
            String fileLoggingLevelValue = fileLoggingLevelPreference.getValue();
            CharSequence fileLoggingLevelLabel = fileLoggingLevelPreference.getEntry();
            Timber.d("onSharedPreferenceChanged(): User set file logging level = \"%s\"", fileLoggingLevelValue);
            fileLoggingLevelPreference.setSummary(formatValueString(R.string.preferences_file_logging_level_summary, fileLoggingLevelLabel));
            requestLoggerChange();
        }
    }

    private void setupApiVersionDialog() {
        setupDialog(R.string.preferences_about_collector_api_version_key, R.string.info_about_collector_api_version_title, R.raw.info_about_collector_api_version_content);
    }

    private void setupErrorReportingAvailability() {
        boolean available = BuildConfig.ACRA_SETTINGS_AVAILABLE;
        if (!available) {
            PreferenceCategory settingsCategoryPreference = findPreference(getString(R.string.preferences_advanced_category_settings_key));
            SwitchPreferenceCompat errorReportingSilentPreference = findPreference(getString(R.string.preferences_error_reporting_silent_key));
            settingsCategoryPreference.removePreference(errorReportingSilentPreference);
        }
    }

    private void requestLoggerChange() {
        Timber.d("requestLoggerChange(): Reinitializing logger");
        Uri storageUri = MyApplication.getPreferencesProvider().getStorageUri();
        if (StorageUtils.canWriteStorageUri(storageUri)) {
            MyApplication.getApplication().initLogger();
        } else {
            if (!MyApplication.getPreferencesProvider().getFileLoggingLevel().equals(getString(R.string.preferences_file_logging_level_default_value))) {
                StorageUtils.requestStorageUri(getActivity(), StorageUtils.PendingAction.REINITIALIZE_LOGGER);
            }
        }
    }

    private void importDatabase() {
        Timber.d("importDatabase(): Importing database");
        Uri storageUri = MyApplication.getPreferencesProvider().getStorageUri();
        if (StorageUtils.canReadStorageUri(storageUri)) {
            DatabaseOperations.importDatabase(MyApplication.getApplication());
        } else {
            StorageUtils.requestStorageUri(getActivity(), StorageUtils.PendingAction.IMPORT_DATABASE);
        }
    }

    private void exportDatabase() {
        Timber.d("exportDatabase(): Exporting database");
        Uri storageUri = MyApplication.getPreferencesProvider().getStorageUri();
        if (StorageUtils.canWriteStorageUri(storageUri)) {
            DatabaseOperations.exportDatabase(MyApplication.getApplication());
        } else {
            StorageUtils.requestStorageUri(getActivity(), StorageUtils.PendingAction.EXPORT_DATABASE);
        }
    }

    private void importPreferences() {
        Timber.d("importPreferences(): Importing preferences");
        Uri storageUri = MyApplication.getPreferencesProvider().getStorageUri();
        if (StorageUtils.canReadStorageUri(storageUri)) {
            PreferencesOperations.importPreferences(MyApplication.getApplication());
        } else {
            StorageUtils.requestStorageUri(getActivity(), StorageUtils.PendingAction.IMPORT_PREFERENCES);
        }
    }

    private void exportPreferences() {
        Timber.d("exportPreferences(): Exporting preferences");
        Uri storageUri = MyApplication.getPreferencesProvider().getStorageUri();
        if (StorageUtils.canWriteStorageUri(storageUri)) {
            PreferencesOperations.exportPreferences(MyApplication.getApplication());
        } else {
            StorageUtils.requestStorageUri(getActivity(), StorageUtils.PendingAction.EXPORT_PREFERENCES);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN, sticky = true)
    public void onEvent(StorageUriPersistedEvent event) {
        if (event.getPendingAction() != StorageUtils.PendingAction.NONE && event.getPendingAction() != StorageUtils.PendingAction.EXPORT_DATA) {
            EventBus.getDefault().removeStickyEvent(event);
            switch (event.getPendingAction()) {
                case REINITIALIZE_LOGGER:
                    requestLoggerChange();
                    break;
                case IMPORT_DATABASE:
                    importDatabase();
                    break;
                case EXPORT_DATABASE:
                    exportDatabase();
                    break;
                case IMPORT_PREFERENCES:
                    importPreferences();
                    break;
                case EXPORT_PREFERENCES:
                    exportPreferences();
                    break;
                default:
                    break;
            }
        }
    }
}
