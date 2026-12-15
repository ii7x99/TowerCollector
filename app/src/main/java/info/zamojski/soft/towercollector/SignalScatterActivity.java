/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector;

import android.os.Bundle;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import java.io.File;
import java.util.List;
import java.util.Locale;

import info.zamojski.soft.towercollector.controls.ScatterChartView;
import info.zamojski.soft.towercollector.stats.SignalAnalysis;
import timber.log.Timber;

/**
 * Full-screen scatter plot of signal strength versus distance from the tower, plus a CSV export
 * of the underlying (distance, dBm) pairs for offline analysis.
 */
public class SignalScatterActivity extends AppCompatActivity {

    private ScatterChartView chart;
    private TextView summary;
    private TextView legend;
    private Button exportButton;
    private List<SignalAnalysis.Pair> pairs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(MyApplication.getCurrentAppTheme());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_signal_scatter);
        Toolbar toolbar = findViewById(R.id.signal_scatter_toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.signal_scatter_title);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        chart = findViewById(R.id.signal_scatter_chart);
        summary = findViewById(R.id.signal_scatter_summary);
        legend = findViewById(R.id.signal_scatter_legend);
        legend.setText(R.string.signal_scatter_legend);
        exportButton = findViewById(R.id.signal_scatter_export);
        exportButton.setEnabled(false);
        exportButton.setOnClickListener(v -> exportCsv());
        load();
    }

    private void load() {
        summary.setText(R.string.signal_scatter_loading);
        new Thread(() -> {
            final List<SignalAnalysis.Pair> result = SignalAnalysis.buildPairs(getApplicationContext());
            runOnUiThread(() -> {
                pairs = result;
                chart.setPoints(result);
                if (result.isEmpty()) {
                    summary.setText(R.string.signal_scatter_empty);
                    exportButton.setEnabled(false);
                } else {
                    summary.setText(String.format(Locale.getDefault(), getString(R.string.signal_scatter_summary), result.size()));
                    exportButton.setEnabled(true);
                }
            });
        }, "SignalPairs").start();
    }

    private void exportCsv() {
        if (pairs == null || pairs.isEmpty())
            return;
        exportButton.setEnabled(false);
        new Thread(() -> {
            String message;
            try {
                File file = SignalAnalysis.exportPairsCsv(getApplicationContext(), pairs);
                message = getString(R.string.signal_scatter_exported, file.getAbsolutePath());
            } catch (Exception ex) {
                Timber.e(ex, "exportCsv(): Failed");
                message = getString(R.string.signal_scatter_export_failed);
            }
            final String finalMessage = message;
            runOnUiThread(() -> {
                Toast.makeText(this, finalMessage, Toast.LENGTH_LONG).show();
                exportButton.setEnabled(true);
            });
        }, "SignalExport").start();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
