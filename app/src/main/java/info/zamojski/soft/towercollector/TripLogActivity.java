/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.dao.TripLogDatabase;
import info.zamojski.soft.towercollector.enums.NetworkGroup;
import info.zamojski.soft.towercollector.model.Trip;

/**
 * Shows past collecting sessions (trips): date, duration, distance, measurements, new cells,
 * operators and the network-type mix. Backed by {@link TripLogDatabase}.
 */
public class TripLogActivity extends AppCompatActivity {

    private TripAdapter adapter;
    private TextView emptyView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(MyApplication.getCurrentAppTheme());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trip_log);
        Toolbar toolbar = findViewById(R.id.trip_log_toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.trip_log_title);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        emptyView = findViewById(R.id.trip_log_empty);
        ListView list = findViewById(R.id.trip_log_list);
        adapter = new TripAdapter();
        list.setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        // DB read off the UI thread
        new Thread(() -> {
            final List<Trip> trips = TripLogDatabase.getInstance(this).getAll();
            runOnUiThread(() -> {
                adapter.setTrips(trips);
                emptyView.setVisibility(trips.isEmpty() ? View.VISIBLE : View.GONE);
            });
        }, "LoadTrips").start();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, R.string.trip_log_clear).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        if (item.getItemId() == 1) {
            new AlertDialog.Builder(this)
                    .setMessage(R.string.trip_log_clear_confirm)
                    .setPositiveButton(android.R.string.ok, (d, w) -> new Thread(() -> {
                        TripLogDatabase.getInstance(this).deleteAll();
                        runOnUiThread(this::reload);
                    }).start())
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private class TripAdapter extends BaseAdapter {
        private List<Trip> trips = new ArrayList<>();

        void setTrips(List<Trip> t) {
            this.trips = t;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return trips.size();
        }

        @Override
        public Object getItem(int position) {
            return trips.get(position);
        }

        @Override
        public long getItemId(int position) {
            return trips.get(position).getId();
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null)
                v = LayoutInflater.from(TripLogActivity.this).inflate(R.layout.item_trip, parent, false);
            Trip t = trips.get(position);
            Date start = new Date(t.getStartAt());
            ((TextView) v.findViewById(R.id.trip_date)).setText(DateFormat.getDateFormat(TripLogActivity.this).format(start));
            String startTime = DateFormat.getTimeFormat(TripLogActivity.this).format(start);
            ((TextView) v.findViewById(R.id.trip_time)).setText(getString(R.string.trip_duration_format, startTime, formatDuration(t.getDurationMillis())));
            ((TextView) v.findViewById(R.id.trip_measurements)).setText(String.format(Locale.getDefault(), "%,d", t.getMeasurements()));
            ((TextView) v.findViewById(R.id.trip_new)).setText(String.format(Locale.getDefault(), "%,d", t.getNewCells()));
            ((TextView) v.findViewById(R.id.trip_distance)).setText(String.format(Locale.getDefault(), "%.1f", t.getDistanceMeters() / 1000.0));
            ((TextView) v.findViewById(R.id.trip_operators)).setText(String.valueOf(t.getOperators()));
            ((TextView) v.findViewById(R.id.trip_networks)).setText(getString(R.string.trip_networks_prefix, formatNetworks(t)));
            return v;
        }
    }

    private String formatDuration(long millis) {
        long h = TimeUnit.MILLISECONDS.toHours(millis);
        long m = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        if (h > 0)
            return String.format(Locale.getDefault(), "%dh %02dm", h, m);
        return String.format(Locale.getDefault(), "%dm", m);
    }

    private String formatNetworks(Trip t) {
        StringBuilder sb = new StringBuilder();
        appendNet(sb, "5G", t.getNetCount(NetworkGroup.Nr));
        appendNet(sb, "4G", t.getNetCount(NetworkGroup.Lte));
        appendNet(sb, "3G", t.getNetCount(NetworkGroup.Wcdma) + t.getNetCount(NetworkGroup.Tdscdma));
        appendNet(sb, "2G", t.getNetCount(NetworkGroup.Gsm));
        return sb.length() == 0 ? "—" : sb.toString();
    }

    private void appendNet(StringBuilder sb, String label, int count) {
        if (count <= 0)
            return;
        if (sb.length() > 0)
            sb.append("  ");
        sb.append(label).append(' ').append(count);
    }
}
