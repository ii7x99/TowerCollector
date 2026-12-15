/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.views;

import java.util.Date;
import java.util.List;
import java.util.Locale;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.R;
import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.enums.NetworkGroup;
import info.zamojski.soft.towercollector.stats.SignalAnalysis;
import info.zamojski.soft.towercollector.utils.OperatorNames;
import info.zamojski.soft.towercollector.events.MeasurementSavedEvent;
import info.zamojski.soft.towercollector.events.PrintMainWindowEvent;
import info.zamojski.soft.towercollector.model.Statistics;
import timber.log.Timber;

import android.os.Bundle;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class MainStatsFragment extends MainFragmentBase {

    private TextView mainStatsLocalTitleTextView;
    private TextView mainStatsGlobalTitleTextView;

    private TextView mainStatsTodayLocationsValueTextView;
    private TextView mainStatsTodayCellsValueTextView;
    private TextView mainStatsLocalLocationsValueTextView;
    private TextView mainStatsLocalCellsValueTextView;
    private TextView mainStatsGlobalLocationsValueTextView;
    private TextView mainStatsGlobalCellsValueTextView;

    private TextView mainStatsToUploadOcidValueTextView;
    private TextView mainStatsToUploadMlsValueTextView;
    private TextView mainStatsToUploadT0stValueTextView;

    private LinearLayout operatorsContainer;
    private LinearLayout networksContainer;
    private LinearLayout signalDistanceContainer;
    private TextView signalSummary;
    private TextView signalHint;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View rootView = inflater.inflate(R.layout.main_stats_fragment, container, false);
        configureControls(rootView);
        return rootView;
    }

    @Override
    protected void configureOnResume() {
        super.configureOnResume();
        Statistics stats = MeasurementsDatabase.getInstance(MyApplication.getApplication()).getMeasurementsStatistics();
        printStatistics(stats);
        refreshBreakdowns();
    }

    @Override
    protected void configureControls(View view) {
        super.configureControls(view);
        mainStatsLocalTitleTextView = view.findViewById(R.id.main_stats_local_title_textview);
        mainStatsGlobalTitleTextView = view.findViewById(R.id.main_stats_global_title_textview);

        mainStatsTodayLocationsValueTextView = view.findViewById(R.id.main_stats_today_locations_value_textview);
        mainStatsTodayCellsValueTextView = view.findViewById(R.id.main_stats_today_cells_value_textview);
        mainStatsLocalLocationsValueTextView = view.findViewById(R.id.main_stats_local_locations_value_textview);
        mainStatsLocalCellsValueTextView = view.findViewById(R.id.main_stats_local_cells_value_textview);
        mainStatsGlobalLocationsValueTextView = view.findViewById(R.id.main_stats_global_locations_value_textview);
        mainStatsGlobalCellsValueTextView = view.findViewById(R.id.main_stats_global_cells_value_textview);

        mainStatsToUploadOcidValueTextView = view.findViewById(R.id.main_stats_to_upload_ocid_locations_value_textview);
        mainStatsToUploadMlsValueTextView = view.findViewById(R.id.main_stats_to_upload_mls_locations_value_textview);
        mainStatsToUploadT0stValueTextView = view.findViewById(R.id.main_stats_to_upload_t0st_locations_value_textview);

        operatorsContainer = view.findViewById(R.id.main_stats_operators_container);
        networksContainer = view.findViewById(R.id.main_stats_networks_container);
        signalDistanceContainer = view.findViewById(R.id.main_stats_signal_distance_container);
        signalSummary = view.findViewById(R.id.main_stats_signal_summary);
        signalHint = view.findViewById(R.id.main_stats_signal_hint);
        View scatterButton = view.findViewById(R.id.main_stats_signal_scatter_button);
        if (scatterButton != null)
            scatterButton.setOnClickListener(v -> startActivity(new android.content.Intent(getActivity(), info.zamojski.soft.towercollector.SignalScatterActivity.class)));
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(MeasurementSavedEvent event) {
        Statistics stats = event.getStatistics();
        printStatistics(stats);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(PrintMainWindowEvent event) {
        Statistics stats = MeasurementsDatabase.getInstance(MyApplication.getApplication()).getMeasurementsStatistics();
        printStatistics(stats);
    }

    private void printStatistics(Statistics stats) {
        Timber.d("printStatistics(): Showing stats %s", stats);
        long sinceLocal = stats.getSinceLocal();
        if (sinceLocal == 0)
            sinceLocal = System.currentTimeMillis();
        mainStatsLocalTitleTextView.setText(String.format(locale, getStringForLocale(R.string.main_stats_local_title), dateTimeFormatStandard.format(new Date(sinceLocal))));
        long sinceGlobal = stats.getSinceGlobal();
        if (sinceGlobal == 0)
            sinceGlobal = System.currentTimeMillis();
        mainStatsGlobalTitleTextView.setText(String.format(locale, getStringForLocale(R.string.main_stats_global_title), dateTimeFormatStandard.format(new Date(sinceGlobal))));
        mainStatsTodayLocationsValueTextView.setText(String.format(locale, "%d", stats.getLocationsToday()));
        mainStatsTodayCellsValueTextView.setText(String.format(locale, "%d (%d)", stats.getCellsToday(), stats.getDiscoveredCellsToday()));
        mainStatsLocalLocationsValueTextView.setText(String.format(locale, "%d", stats.getLocationsLocal()));
        mainStatsLocalCellsValueTextView.setText(String.format(locale, "%d (%d)", stats.getCellsLocal(), stats.getDiscoveredCellsLocal()));
        mainStatsGlobalLocationsValueTextView.setText(String.format(locale, "%d", stats.getLocationsGlobal()));
        mainStatsGlobalCellsValueTextView.setText(String.format(locale, "%d", stats.getDiscoveredCellsGlobal()));
        mainStatsToUploadOcidValueTextView.setText(String.format(locale, "%d", stats.getToUploadOcid()));
        mainStatsToUploadMlsValueTextView.setText(String.format(locale, "%d", stats.getToUploadMls()));
        mainStatsToUploadT0stValueTextView.setText(String.format(locale, "%d", stats.getToUploadT0st()));
    }

    private void refreshBreakdowns() {
        new Thread(() -> {
            try {
                final MeasurementsDatabase db = MeasurementsDatabase.getInstance(MyApplication.getApplication());
                final List<MeasurementsDatabase.Breakdown> operators = db.getOperatorBreakdown();
                final List<MeasurementsDatabase.Breakdown> networks = db.getNetworkBreakdown();
                final MeasurementsDatabase.SignalStats signal = db.getSignalStats();
                final List<SignalAnalysis.Bucket> buckets = SignalAnalysis.buildDistanceProfile(MyApplication.getApplication());
                if (!isAdded())
                    return;
                requireActivity().runOnUiThread(() -> populateBreakdowns(operators, networks, signal, buckets));
            } catch (Exception ex) {
                Timber.w(ex, "refreshBreakdowns(): Failed");
            }
        }, "StatsBreakdowns").start();
    }

    private void populateBreakdowns(List<MeasurementsDatabase.Breakdown> operators,
                                    List<MeasurementsDatabase.Breakdown> networks,
                                    MeasurementsDatabase.SignalStats signal,
                                    List<SignalAnalysis.Bucket> buckets) {
        if (operatorsContainer == null)
            return;
        LayoutInflater inflater = LayoutInflater.from(getActivity());

        operatorsContainer.removeAllViews();
        if (operators.isEmpty())
            addPlaceholder(operatorsContainer, inflater);
        for (MeasurementsDatabase.Breakdown b : operators)
            addBreakdownRow(operatorsContainer, inflater, OperatorNames.friendly(b.label), b.cells, b.points);

        networksContainer.removeAllViews();
        if (networks.isEmpty())
            addPlaceholder(networksContainer, inflater);
        for (MeasurementsDatabase.Breakdown b : networks)
            addBreakdownRow(networksContainer, inflater, networkLabel(b.netValue), b.cells, b.points);

        if (signal.count > 0) {
            signalSummary.setText(String.format(locale, getStringForLocale(R.string.main_stats_signal_summary_format),
                    signal.min, signal.max, Math.round(signal.avg), signal.count));
        } else {
            signalSummary.setText(R.string.main_stats_signal_summary_empty);
        }

        signalDistanceContainer.removeAllViews();
        boolean anyBucket = false;
        for (SignalAnalysis.Bucket bucket : buckets) {
            if (bucket.count > 0) {
                anyBucket = true;
                addSignalRow(signalDistanceContainer, inflater, bucket);
            }
        }
        signalHint.setVisibility(anyBucket ? View.GONE : View.VISIBLE);
    }

    private void addBreakdownRow(LinearLayout container, LayoutInflater inflater, String label, int cells, int points) {
        View row = inflater.inflate(R.layout.item_breakdown_row, container, false);
        ((TextView) row.findViewById(R.id.breakdown_label)).setText(label);
        ((TextView) row.findViewById(R.id.breakdown_value)).setText(
                String.format(locale, getStringForLocale(R.string.main_stats_breakdown_value), cells, points));
        container.addView(row);
    }

    private void addPlaceholder(LinearLayout container, LayoutInflater inflater) {
        View row = inflater.inflate(R.layout.item_breakdown_row, container, false);
        ((TextView) row.findViewById(R.id.breakdown_label)).setText(R.string.main_stats_none);
        container.addView(row);
    }

    private void addSignalRow(LinearLayout container, LayoutInflater inflater, SignalAnalysis.Bucket bucket) {
        View row = inflater.inflate(R.layout.item_signal_row, container, false);
        ((TextView) row.findViewById(R.id.signal_label)).setText(bucket.label);
        ((TextView) row.findViewById(R.id.signal_value)).setText(
                String.format(locale, getStringForLocale(R.string.main_stats_signal_value_format), (int) Math.round(bucket.avgDbm), bucket.count));
        // stronger (less negative) signal -> longer bar; map -120..-50 dBm to 0..1
        float frac = (float) ((bucket.avgDbm + 120.0) / 70.0);
        frac = Math.max(0.03f, Math.min(1f, frac));
        View fill = row.findViewById(R.id.signal_bar_fill);
        View rest = row.findViewById(R.id.signal_bar_rest);
        ((LinearLayout.LayoutParams) fill.getLayoutParams()).weight = frac;
        ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = 1f - frac;
        fill.requestLayout();
        container.addView(row);
    }

    private String networkLabel(int netValue) {
        switch (NetworkGroup.fromValue(netValue)) {
            case Gsm: return "2G (GSM)";
            case Wcdma: return "3G (UMTS)";
            case Tdscdma: return "3G (TD-SCDMA)";
            case Lte: return "4G (LTE)";
            case Nr: return "5G (NR)";
            case Cdma: return "CDMA";
            default: return "Unknown";
        }
    }
}
