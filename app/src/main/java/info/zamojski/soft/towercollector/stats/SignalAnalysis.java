/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.stats;

import android.content.Context;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import android.database.sqlite.SQLiteStatement;

import java.util.ArrayList;
import java.util.List;

import info.zamojski.soft.towercollector.dao.MeasurementsDatabase;
import info.zamojski.soft.towercollector.map.OcidCellsDatabase;

/**
 * Builds a signal-strength-versus-distance-from-tower profile by pairing each serving-cell
 * reading's dBm with the tower's position from OpenCelliD. Needs the gap map data downloaded.
 */
public final class SignalAnalysis {

    // upper edge (metres) of each distance bucket; last bucket is "beyond the previous edge"
    private static final int[] BUCKET_EDGES = {250, 500, 1000, 2000, 5000};
    private static final int MAX_SAMPLES = 20000;

    private SignalAnalysis() {
    }

    public static class Bucket {
        public final String label;
        public double avgDbm;
        public int count;
        public Bucket(String label) {
            this.label = label;
        }
    }

    public static class Pair {
        public final float distanceMeters;
        public final int dbm;
        public final int netValue;
        public Pair(float distanceMeters, int dbm, int netValue) {
            this.distanceMeters = distanceMeters;
            this.dbm = dbm;
            this.netValue = netValue;
        }
    }

    /**
     * Raw (distance-from-tower, dBm) pairs for every serving reading whose cell is in OpenCelliD.
     * Empty when the gap map data isn't downloaded.
     */
    public static java.util.List<Pair> buildPairs(Context context) {
        java.util.List<Pair> pairs = new ArrayList<>();
        OcidCellsDatabase ocid = OcidCellsDatabase.getInstance(context);
        if (ocid.getDownloadedMccs().isEmpty())
            return pairs;
        java.util.List<long[]> samples = MeasurementsDatabase.getInstance(context).getServingSignalSamples(MAX_SAMPLES);
        SQLiteStatement latQuery = ocid.preparePositionLatQuery();
        SQLiteStatement lonQuery = ocid.preparePositionLonQuery();
        try {
            for (long[] s : samples) {
                double[] pos = ocid.getCellPosition(latQuery, lonQuery, s[0], s[1], s[2], s[3]);
                if (pos == null)
                    continue;
                float distance = (float) haversineMeters(s[5] / 1e6, s[6] / 1e6, pos[0], pos[1]);
                pairs.add(new Pair(distance, (int) s[4], (int) s[7]));
            }
        } finally {
            latQuery.close();
            lonQuery.close();
        }
        return pairs;
    }

    /**
     * Writes the pairs as CSV (distance_m,dbm) to the app's external files dir and returns the file.
     */
    public static File exportPairsCsv(Context context, java.util.List<Pair> pairs) throws Exception {
        File dir = new File(context.getExternalFilesDir(null), "signal_exports");
        if (!dir.exists())
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        File file = new File(dir, "signal-distance-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".csv");
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            w.write("distance_m,dbm\r\n");
            for (Pair p : pairs) {
                w.write(String.format(Locale.US, "%.1f,%d\r\n", p.distanceMeters, p.dbm));
            }
        }
        return file;
    }

    /**
     * @return one bucket per distance range (always {@code BUCKET_EDGES.length + 1} entries), or an
     *         empty list when OpenCelliD data isn't available to locate any tower.
     */
    public static List<Bucket> buildDistanceProfile(Context context) {
        List<Bucket> buckets = new ArrayList<>();
        int prev = 0;
        for (int edge : BUCKET_EDGES) {
            buckets.add(new Bucket("<" + formatKm(edge)));
            prev = edge;
        }
        buckets.add(new Bucket(">" + formatKm(prev)));

        OcidCellsDatabase ocid = OcidCellsDatabase.getInstance(context);
        if (ocid.getDownloadedMccs().isEmpty())
            return new ArrayList<>(); // can't locate towers without OpenCelliD data

        List<long[]> samples = MeasurementsDatabase.getInstance(context).getServingSignalSamples(MAX_SAMPLES);
        double[] sum = new double[buckets.size()];
        int paired = 0;
        SQLiteStatement latQuery = ocid.preparePositionLatQuery();
        SQLiteStatement lonQuery = ocid.preparePositionLonQuery();
        try {
            for (long[] s : samples) {
                double[] pos = ocid.getCellPosition(latQuery, lonQuery, s[0], s[1], s[2], s[3]);
                if (pos == null)
                    continue;
                double distance = haversineMeters(s[5] / 1e6, s[6] / 1e6, pos[0], pos[1]);
                int idx = bucketIndex(distance);
                sum[idx] += s[4];
                buckets.get(idx).count++;
                paired++;
            }
        } finally {
            latQuery.close();
            lonQuery.close();
        }
        if (paired == 0)
            return new ArrayList<>();
        for (int i = 0; i < buckets.size(); i++) {
            if (buckets.get(i).count > 0)
                buckets.get(i).avgDbm = sum[i] / buckets.get(i).count;
        }
        return buckets;
    }

    private static int bucketIndex(double distanceMeters) {
        for (int i = 0; i < BUCKET_EDGES.length; i++) {
            if (distanceMeters < BUCKET_EDGES[i])
                return i;
        }
        return BUCKET_EDGES.length;
    }

    private static String formatKm(int meters) {
        if (meters < 1000)
            return meters + "m";
        return (meters / 1000) + "km";
    }

    private static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double R = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
