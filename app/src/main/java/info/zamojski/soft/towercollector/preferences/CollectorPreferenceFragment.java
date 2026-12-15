/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.preferences;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.preference.MultiSelectListPreference;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import androidx.annotation.RequiresApi;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import info.zamojski.soft.towercollector.CollectorService;
import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import info.zamojski.soft.towercollector.utils.GpsUtils;
import info.zamojski.soft.towercollector.utils.PermissionUtils;
import permissions.dispatcher.NeedsPermission;
import permissions.dispatcher.OnNeverAskAgain;
import permissions.dispatcher.OnPermissionDenied;
import permissions.dispatcher.OnShowRationale;
import permissions.dispatcher.PermissionRequest;
import permissions.dispatcher.RuntimePermissions;
import timber.log.Timber;

@RuntimePermissions
public class CollectorPreferenceFragment extends DialogEnabledPreferenceFragment implements OnSharedPreferenceChangeListener {

    private ListPreference collectorKeepScreenOnPreference;
    private ListPreference collectorLowBatteryActionPreference;
    private SwitchPreferenceCompat startCollectorAtBootPreference;
    private SwitchPreferenceCompat carAutoCollectPreference;
    private MultiSelectListPreference carDevicesPreference;
    // the switch that asked for background permissions, unchecked again if they are denied
    private SwitchPreferenceCompat pendingPermissionPreference;

    private final ActivityResultLauncher<String> bluetoothPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    loadCarDevices();
                    if (carDevicesPreference != null && carDevicesPreference.getEntries().length > 0)
                        onDisplayPreferenceDialog(carDevicesPreference);
                } else {
                    Toast.makeText(getActivity(), R.string.preferences_car_auto_collect_bluetooth_denied, Toast.LENGTH_LONG).show();
                }
            });

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        addPreferencesFromResource(R.xml.preferences_collector);

        collectorKeepScreenOnPreference = findPreference(getString(R.string.preferences_collector_keep_screen_on_mode_key));
        collectorLowBatteryActionPreference = findPreference(getString(R.string.preferences_collector_low_battery_action_key));
        startCollectorAtBootPreference = findPreference(getString(R.string.preferences_start_collector_at_boot_key));
        carAutoCollectPreference = findPreference(getString(R.string.preferences_car_auto_collect_enabled_key));
        carDevicesPreference = findPreference(getString(R.string.preferences_car_auto_collect_devices_key));
        pendingPermissionPreference = startCollectorAtBootPreference;

        setupCollectorAtBootPreference();
        setupCarAutoCollectPreferences();
        setupHealthCheckPreference();
        setupNeighboringCellsDialog();
        setupCollectorKeepScreenOnDialog();
        setupNotifyMeasurementsCollectedDialog();

        setupHideCollectorNotificationAvailability();
    }

    private void setupCollectorAtBootPreference() {
        startCollectorAtBootPreference.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                if (newValue.equals(false)) {
                    Timber.d("onStartCollectorAtBootChangeListener(): Disabling start at boot");
                } else {
                    Timber.d("onStartCollectorAtBootChangeListener(): Requesting permission");
                    requestBackgroundCollectorPermissions(startCollectorAtBootPreference);
                }
                return true;
            }
        });
    }

    private void requestBackgroundCollectorPermissions(SwitchPreferenceCompat source) {
        pendingPermissionPreference = source;
        // For R+ apps, background permissions must be requested after foreground permissions are already granted
        if (GpsUtils.isBackgroundLocationPermissionHidden()
                && !PermissionUtils.hasPermissions(MyApplication.getApplication(), Manifest.permission.ACCESS_FINE_LOCATION)) {
            CollectorPreferenceFragmentPermissionsDispatcher.requestStartAtBootWithPermissionCheck(CollectorPreferenceFragment.this);
            return;
        }
        // NOTE: delegate the permission handling to generated method
        if (GpsUtils.isBackgroundLocationAware()) {
            if (PermissionUtils.isNotificationPermissionRequired()) {
                CollectorPreferenceFragmentPermissionsDispatcher.requestStartAtBootApi33WithPermissionCheck(CollectorPreferenceFragment.this);
            } else {
                CollectorPreferenceFragmentPermissionsDispatcher.requestStartAtBootApi29WithPermissionCheck(CollectorPreferenceFragment.this);
            }
        } else {
            CollectorPreferenceFragmentPermissionsDispatcher.requestStartAtBootWithPermissionCheck(CollectorPreferenceFragment.this);
        }
    }

    private void setupCarAutoCollectPreferences() {
        carAutoCollectPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            if (Boolean.TRUE.equals(newValue)) {
                Timber.d("onCarAutoCollectChangeListener(): Requesting permissions");
                // same background location requirements as starting at boot
                requestBackgroundCollectorPermissions(carAutoCollectPreference);
            }
            return true;
        });
        carDevicesPreference.setOnPreferenceClickListener(preference -> {
            if (!hasBluetoothPermission()) {
                bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT);
                return true; // don't open the empty picker
            }
            loadCarDevices();
            return false;
        });
        carDevicesPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            @SuppressWarnings("unchecked")
            Set<String> selected = (Set<String>) newValue;
            updateCarDevicesSummary(selected);
            if (!selected.isEmpty())
                askForUnrestrictedBatteryIfNeeded();
            return true;
        });
        loadCarDevices();
    }

    private void setupHealthCheckPreference() {
        SwitchPreferenceCompat health = findPreference(getString(R.string.preferences_health_check_enabled_key));
        if (health != null) {
            health.setOnPreferenceChangeListener((preference, newValue) -> {
                info.zamojski.soft.towercollector.utils.HealthCheckWorker.schedule(MyApplication.getApplication(), Boolean.TRUE.equals(newValue));
                return true;
            });
        }
    }

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || PermissionUtils.hasPermission(MyApplication.getApplication(), Manifest.permission.BLUETOOTH_CONNECT);
    }

    @SuppressLint("MissingPermission") // checked by hasBluetoothPermission()
    private void loadCarDevices() {
        List<String> names = new ArrayList<>();
        List<String> addresses = new ArrayList<>();
        if (hasBluetoothPermission()) {
            try {
                BluetoothManager manager = (BluetoothManager) MyApplication.getApplication().getSystemService(Context.BLUETOOTH_SERVICE);
                BluetoothAdapter adapter = manager != null ? manager.getAdapter() : null;
                if (adapter != null) {
                    for (BluetoothDevice device : adapter.getBondedDevices()) {
                        String name = device.getName();
                        names.add(name != null ? name : device.getAddress());
                        addresses.add(device.getAddress());
                    }
                }
            } catch (SecurityException ex) {
                Timber.w(ex, "loadCarDevices(): Cannot read paired devices");
            }
        }
        carDevicesPreference.setEntries(names.toArray(new CharSequence[0]));
        carDevicesPreference.setEntryValues(addresses.toArray(new CharSequence[0]));
        updateCarDevicesSummary(carDevicesPreference.getValues());
    }

    private void updateCarDevicesSummary(Set<String> selected) {
        if (!hasBluetoothPermission()) {
            carDevicesPreference.setSummary(R.string.preferences_car_auto_collect_devices_no_permission_summary);
            return;
        }
        List<String> selectedNames = new ArrayList<>();
        CharSequence[] entries = carDevicesPreference.getEntries();
        CharSequence[] values = carDevicesPreference.getEntryValues();
        for (int i = 0; i < values.length; i++) {
            if (selected.contains(values[i].toString()))
                selectedNames.add(entries[i].toString());
        }
        if (selectedNames.isEmpty()) {
            carDevicesPreference.setSummary(R.string.preferences_car_auto_collect_devices_none_summary);
        } else {
            carDevicesPreference.setSummary(android.text.TextUtils.join(", ", selectedNames));
        }
    }

    private void askForUnrestrictedBatteryIfNeeded() {
        PowerManager powerManager = (PowerManager) MyApplication.getApplication().getSystemService(Context.POWER_SERVICE);
        if (powerManager == null || powerManager.isIgnoringBatteryOptimizations(MyApplication.getApplication().getPackageName()))
            return;
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.preferences_car_auto_collect_battery_title)
                .setMessage(R.string.preferences_car_auto_collect_battery_message)
                .setCancelable(true)
                .setPositiveButton(R.string.dialog_settings, (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    } catch (Exception ex) {
                        PermissionUtils.openAppSettings(MyApplication.getApplication());
                    }
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    private void setupHideCollectorNotificationAvailability() {
        boolean available = Build.VERSION.SDK_INT < Build.VERSION_CODES.O;
        if (!available) {
            PreferenceCategory settingsCategoryPreference = findPreference(getString(R.string.preferences_general_category_settings_key));
            SwitchPreferenceCompat hideCollectorNotificationPreference = findPreference(getString(R.string.preferences_hide_collector_notification_key));
            settingsCategoryPreference.removePreference(hideCollectorNotificationPreference);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        PreferenceManager.getDefaultSharedPreferences(getActivity()).registerOnSharedPreferenceChangeListener(this);
        // set summaries
        setupListPreferenceSummary(collectorKeepScreenOnPreference, R.string.preferences_collector_keep_screen_on_summary);
        setupListPreferenceSummary(collectorLowBatteryActionPreference, R.string.preferences_collector_low_battery_action_summary);
        loadCarDevices();
        if (carAutoCollectPreference.isChecked() && GpsUtils.isBackgroundLocationAware() && !PermissionUtils.hasPermission(getContext(), Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            carAutoCollectPreference.setChecked(false);
            Toast.makeText(getActivity(), R.string.permission_collector_denied_background_location_message, Toast.LENGTH_LONG).show();
        }
        if (startCollectorAtBootPreference.isChecked() && GpsUtils.isBackgroundLocationAware() && !PermissionUtils.hasPermission(getContext(), Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            startCollectorAtBootPreference.setChecked(false);
            pendingPermissionPreference = startCollectorAtBootPreference;
            if (GpsUtils.isBackgroundLocationPermissionHidden()) {
                if (GpsUtils.isBackgroundLocationAware()) {
                    if (PermissionUtils.isNotificationPermissionRequired()) {
                        CollectorPreferenceFragmentPermissionsDispatcher.requestStartAtBootApi33WithPermissionCheck(CollectorPreferenceFragment.this);
                    } else {
                        CollectorPreferenceFragmentPermissionsDispatcher.requestStartAtBootApi29WithPermissionCheck(CollectorPreferenceFragment.this);
                    }
                }
            } else {
                Toast.makeText(getActivity(), R.string.permission_collector_denied_background_location_message, Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        PreferenceManager.getDefaultSharedPreferences(getActivity()).unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (getString(R.string.preferences_collector_keep_screen_on_mode_key).equals(key)) {
            String collectorKeepScreenOnValue = collectorKeepScreenOnPreference.getValue();
            CharSequence collectorKeepScreenOnLabel = collectorKeepScreenOnPreference.getEntry();
            Timber.d("onSharedPreferenceChanged(): User set keep screen on = \"%s\"", collectorKeepScreenOnValue);
            collectorKeepScreenOnPreference.setSummary(formatValueString(R.string.preferences_collector_keep_screen_on_summary, collectorKeepScreenOnLabel));
            if (MyApplication.isBackgroundTaskRunning(CollectorService.class)) {
                Toast.makeText(getActivity(), R.string.preferences_restart_collector, Toast.LENGTH_SHORT).show();
            }
        } else if (getString(R.string.preferences_collector_low_battery_action_key).equals(key)) {
            String collectorLowBatteryActionValue = collectorLowBatteryActionPreference.getValue();
            CharSequence collectorLowBatteryActionLabel = collectorLowBatteryActionPreference.getEntry();
            Timber.d("onSharedPreferenceChanged(): User set low battery action = \"%s\"", collectorLowBatteryActionValue);
            collectorLowBatteryActionPreference.setSummary(formatValueString(R.string.preferences_collector_low_battery_action_summary, collectorLowBatteryActionLabel));
        }
    }

    private void setupNeighboringCellsDialog() {
        setupDialog(R.string.preferences_about_neighboring_cells_key, R.string.info_about_neighboring_cells_title, R.raw.info_about_neighboring_cells_content);
    }

    private void setupNotifyMeasurementsCollectedDialog() {
        setupDialog(R.string.preferences_about_collector_keep_screen_on_key, R.string.info_about_collector_keep_screen_on_title, R.raw.info_about_collector_keep_screen_on_content);
    }

    private void setupCollectorKeepScreenOnDialog() {
        setupDialog(R.string.preferences_about_notify_measurements_collected_key, R.string.info_about_notify_measurements_collected_title, R.raw.info_about_notify_measurements_collected_content, true);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @NeedsPermission({Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.FOREGROUND_SERVICE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void requestStartAtBootApi33() {
        requestStartAtBootInternal();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @NeedsPermission({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void requestStartAtBootApi29() {
        requestStartAtBootInternal();
    }

    @NeedsPermission({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void requestStartAtBoot() {
        requestStartAtBootInternal();
    }

    private void requestStartAtBootInternal() {
        Timber.d("requestStartAtBootInternal(): Called");
        // Do nothing but request needed permissions so the service can be started by system
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @OnShowRationale({Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.FOREGROUND_SERVICE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootRationaleApi33(final PermissionRequest request) {
        onStartAtBootRationaleInternal(request);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @OnShowRationale({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootRationaleApi29(final PermissionRequest request) {
        onStartAtBootRationaleInternal(request);
    }

    @OnShowRationale({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootRationale(final PermissionRequest request) {
        onStartAtBootRationaleInternal(request);
    }

    private void onStartAtBootRationaleInternal(PermissionRequest request) {
        String message = getString(GpsUtils.isPreciseLocationAware() ? R.string.permission_collector_rationale_api31_message : R.string.permission_collector_rationale_message);
        if (GpsUtils.isBackgroundLocationAware()) {
            message += "\n\n" + getString(GpsUtils.isBackgroundLocationPermissionHidden()
                    ? (!PermissionUtils.hasPermission(MyApplication.getApplication(), Manifest.permission.ACCESS_FINE_LOCATION) ? R.string.permission_collector_rationale_background_location_2_step_api30_message : R.string.permission_collector_rationale_background_location_api30_message)
                    : R.string.permission_collector_rationale_background_location_api29_message);
        }
        message += "\n\n" + getString(R.string.permission_collector_rationale_background_location_compliance_message);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.permission_required)
                .setMessage(message)
                .setCancelable(true)
                .setPositiveButton(R.string.dialog_proceed, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        request.proceed();
                    }
                })
                .setNegativeButton(R.string.dialog_cancel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        request.cancel();
                    }
                })
                .show();
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @OnPermissionDenied({Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.FOREGROUND_SERVICE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootPermissionDeniedApi33() {
        onStartAtBootPermissionDeniedInternal();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @OnPermissionDenied({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootPermissionDeniedApi29() {
        onStartAtBootPermissionDeniedInternal();
    }

    @OnPermissionDenied({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootPermissionDenied() {
        onStartAtBootPermissionDeniedInternal();
    }

    private void onStartAtBootPermissionDeniedInternal() {
        pendingPermissionPreference.setChecked(false);
        Toast.makeText(getActivity(), R.string.permission_collector_denied_message, Toast.LENGTH_LONG).show();
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @OnNeverAskAgain({Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.FOREGROUND_SERVICE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootNeverAskAgainApi33() {
        onStartAtBootNeverAskAgainInternal();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    @OnNeverAskAgain({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootNeverAskAgainApi29() {
        onStartAtBootNeverAskAgainInternal();
    }

    @OnNeverAskAgain({Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.READ_PHONE_STATE})
    void onStartAtBootNeverAskAgain() {
        onStartAtBootNeverAskAgainInternal();
    }

    void onStartAtBootNeverAskAgainInternal() {
        pendingPermissionPreference.setChecked(false);
        String message = getString(GpsUtils.isBackgroundLocationAware() ? R.string.permission_collector_never_ask_again_background_location_api29_message : R.string.permission_collector_never_ask_again_message);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.permission_denied)
                .setMessage(message)
                .setCancelable(true)
                .setPositiveButton(R.string.dialog_settings, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        PermissionUtils.openAppSettings(MyApplication.getApplication());
                    }
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // NOTE: delegate the permission handling to generated method
        CollectorPreferenceFragmentPermissionsDispatcher.onRequestPermissionsResult(this, requestCode, grantResults);
    }
}
