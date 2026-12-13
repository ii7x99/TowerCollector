/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.preferences;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.Toast;

import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;

import org.greenrobot.eventbus.EventBus;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.events.MapEnabledChangedEvent;
import info.zamojski.soft.towercollector.map.OcidCellsDatabase;
import info.zamojski.soft.towercollector.map.OcidCellsDownloadWorker;
import info.zamojski.soft.towercollector.utils.MapUtils;

public class MapPreferenceFragment extends DialogEnabledPreferenceFragment implements SharedPreferences.OnSharedPreferenceChangeListener {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_map);

        MapUtils.configureMap(MyApplication.getApplication());
        setupClearCache();
        setupOcidDownload();
    }

    private static final String OCID_DOWNLOAD_WORK_NAME = "ocid_cells_download";
    private static java.util.UUID lastShownDownloadId;
    private boolean sawDownloadRunning = false;

    private void setupOcidDownload() {
        Preference preference = findPreference(getString(R.string.preferences_main_map_ocid_download_key));
        preference.setOnPreferenceClickListener(p -> {
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(OcidCellsDownloadWorker.class)
                    .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .addTag(OcidCellsDownloadWorker.WORKER_TAG)
                    .build();
            WorkManager.getInstance(MyApplication.getApplication())
                    .enqueueUniqueWork(OCID_DOWNLOAD_WORK_NAME, ExistingWorkPolicy.KEEP, request);
            return true;
        });
        WorkManager.getInstance(MyApplication.getApplication())
                .getWorkInfosForUniqueWorkLiveData(OCID_DOWNLOAD_WORK_NAME)
                .observe(this, infos -> {
                    if (infos == null || infos.isEmpty())
                        return;
                    WorkInfo info = infos.get(0);
                    if (!info.getState().isFinished()) {
                        preference.setSummary(R.string.preferences_main_map_ocid_download_running);
                        preference.setEnabled(false);
                        sawDownloadRunning = true;
                        return;
                    }
                    preference.setEnabled(true);
                    String message = info.getOutputData().getString(OcidCellsDownloadWorker.OUTPUT_MESSAGE);
                    // show each result only once
                    if (message != null && info.getState() != WorkInfo.State.CANCELLED && sawDownloadRunning && !info.getId().equals(lastShownDownloadId)) {
                        lastShownDownloadId = info.getId();
                        Toast.makeText(MyApplication.getApplication(), message, Toast.LENGTH_LONG).show();
                    }
                    refreshOcidSummary();
                });
    }

    private void refreshOcidSummary() {
        Preference preference = findPreference(getString(R.string.preferences_main_map_ocid_download_key));
        if (preference == null)
            return;
        new Thread(() -> {
            String summary;
            try {
                OcidCellsDatabase ocidDb = OcidCellsDatabase.getInstance(MyApplication.getApplication());
                List<OcidCellsDatabase.DownloadInfo> downloads = ocidDb.getDownloads();
                if (downloads.isEmpty()) {
                    summary = null;
                } else {
                    List<String> lines = new ArrayList<>();
                    for (OcidCellsDatabase.DownloadInfo d : downloads) {
                        lines.add(String.format(Locale.getDefault(), "MCC %d: %,d cells · %s", d.mcc, d.cellCount,
                                DateFormat.getDateFormat(MyApplication.getApplication()).format(new Date(d.downloadedAt))));
                    }
                    // how many of your cells would be new to OpenCelliD
                    Set<Integer> mccs = ocidDb.getDownloadedMccs();
                    int newCells = 0;
                    android.database.sqlite.SQLiteStatement query = ocidDb.prepareContainsQuery();
                    try {
                        for (long[] cell : MeasurementsDatabase.getInstance(MyApplication.getApplication()).getAllValidCellKeys()) {
                            if (mccs.contains((int) cell[0]) && !ocidDb.containsCell(query, cell[0], cell[1], cell[2], cell[3]))
                                newCells++;
                        }
                    } finally {
                        query.close();
                    }
                    lines.add(MyApplication.getApplication().getString(R.string.preferences_main_map_ocid_download_new_cells, newCells));
                    summary = android.text.TextUtils.join("\n", lines);
                }
            } catch (Exception ex) {
                summary = null;
            }
            final String finalSummary = summary;
            if (getActivity() == null)
                return;
            getActivity().runOnUiThread(() -> {
                if (finalSummary == null)
                    preference.setSummary(R.string.preferences_main_map_ocid_download_summary_empty);
                else
                    preference.setSummary(finalSummary);
            });
        }, "OcidSummary").start();
    }

    private void setupClearCache() {
        PreferenceScreen preference = findPreference(getString(R.string.preferences_main_map_clear_cache_key));
        preference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                MapUtils.clearMapCache(getActivity());
                return true;
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        PreferenceManager.getDefaultSharedPreferences(getActivity()).registerOnSharedPreferenceChangeListener(this);
        refreshOcidSummary();
    }

    @Override
    public void onPause() {
        super.onPause();
        PreferenceManager.getDefaultSharedPreferences(getActivity()).unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (getString(R.string.preferences_main_map_enable_key).equals(key)) {
            MyApplication.getPreferencesProvider().invalidateMainMapEnabledCache();
            EventBus.getDefault().postSticky(new MapEnabledChangedEvent());
        } else if (getString(R.string.preferences_main_map_cache_size_key).equals(key)) {
            MapUtils.setMapCacheLimits();
        }
    }
}
