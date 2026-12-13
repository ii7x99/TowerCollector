/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.map;

import android.content.Context;
import android.telephony.TelephonyManager;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.greenrobot.eventbus.EventBus;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.events.PrintMainWindowEvent;
import info.zamojski.soft.towercollector.io.network.compatibility.ExtendedOkHttpClientBuilder;
import info.zamojski.soft.towercollector.utils.OpenCellIdUtils;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import timber.log.Timber;

/**
 * Downloads OpenCelliD's cell list for the countries you collect in (your cells' MCCs plus the
 * network you're on now) into {@link OcidCellsDatabase}.
 * OpenCelliD limits how often these files can be downloaded per day, so this runs only on request.
 */
public class OcidCellsDownloadWorker extends Worker {

    public static final String WORKER_TAG = "OCID_CELLS_DOWNLOAD";
    public static final String OUTPUT_MESSAGE = "message";

    private static final String DOWNLOAD_URL = "https://opencellid.org/ocid/downloads?token=%s&type=mcc&file=%d.csv.gz";

    public OcidCellsDownloadWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Set<Integer> mccs = getMccsToDownload();
        if (mccs.isEmpty()) {
            return Result.failure(message("No country found yet. Collect a few measurements first."));
        }
        String apiKey = OpenCellIdUtils.getApiKey();
        if (apiKey == null || !OpenCellIdUtils.isApiKeyValid(apiKey)) {
            return Result.failure(message("Set your own OpenCelliD API key in Upload settings first."));
        }

        OkHttpClient client = new ExtendedOkHttpClientBuilder()
                .newBuilder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build();
        List<String> results = new ArrayList<>();
        boolean anySuccess = false;
        for (int mcc : mccs) {
            if (isStopped())
                return Result.failure(message("Cancelled"));
            String url = String.format(java.util.Locale.ENGLISH, DOWNLOAD_URL, apiKey, mcc);
            try (Response response = client.newCall(new Request.Builder().url(url).get().build()).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    results.add("MCC " + mcc + ": HTTP " + response.code());
                    continue;
                }
                InputStream body = new BufferedInputStream(response.body().byteStream());
                // a valid file is gzip; errors (bad key, daily limit) come back as short text
                body.mark(512);
                int b1 = body.read(), b2 = body.read();
                body.reset();
                if (b1 != 0x1f || b2 != 0x8b) {
                    byte[] buffer = new byte[300];
                    int read = body.read(buffer);
                    String text = read > 0 ? new String(buffer, 0, read).trim() : "unknown error";
                    results.add("MCC " + mcc + ": " + text);
                    continue;
                }
                int count = OcidCellsDatabase.getInstance(getApplicationContext()).importCountryFile(mcc, body);
                results.add("MCC " + mcc + ": " + count + " cells");
                anySuccess = true;
            } catch (Exception ex) {
                Timber.e(ex, "doWork(): Download failed for MCC %s", mcc);
                results.add("MCC " + mcc + ": " + ex.getMessage());
            }
        }
        info.zamojski.soft.towercollector.collector.SmartSampling.invalidate(); // new data changes which cells are "new"
        EventBus.getDefault().post(new PrintMainWindowEvent()); // refresh the map
        String summary = android.text.TextUtils.join("\n", results);
        return anySuccess ? Result.success(message(summary)) : Result.failure(message(summary));
    }

    private Set<Integer> getMccsToDownload() {
        Set<Integer> mccs = new LinkedHashSet<>();
        try {
            TelephonyManager tm = (TelephonyManager) getApplicationContext().getSystemService(Context.TELEPHONY_SERVICE);
            String operator = tm != null ? tm.getNetworkOperator() : null;
            if (operator != null && operator.length() >= 3)
                mccs.add(Integer.parseInt(operator.substring(0, 3)));
        } catch (Exception ex) {
            Timber.w(ex, "getMccsToDownload(): Cannot read current network");
        }
        mccs.addAll(MeasurementsDatabase.getInstance(MyApplication.getApplication()).getDistinctMccs());
        mccs.remove(0);
        return mccs;
    }

    private static Data message(String text) {
        return new Data.Builder().putString(OUTPUT_MESSAGE, text).build();
    }
}
