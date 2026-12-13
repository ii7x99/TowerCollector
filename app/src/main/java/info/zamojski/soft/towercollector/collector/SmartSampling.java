/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.collector;

import android.database.sqlite.SQLiteStatement;
import android.location.Location;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import info.zamojski.soft.towercollector.MyApplication;
import info.zamojski.soft.towercollector.map.OcidCellsDatabase;
import info.zamojski.soft.towercollector.model.Cell;
import timber.log.Timber;

/**
 * Decides how far apart readings should be, so samples go where they help OpenCelliD most:
 * <ul>
 * <li>cell OpenCelliD doesn't know: every {@value #NEW_CELL_DISTANCE} m (dense samples pin down a new tower)</li>
 * <li>cell OpenCelliD knows from few samples, or country not downloaded: the default distance</li>
 * <li>cell OpenCelliD knows well: every {@value #WELL_KNOWN_CELL_DISTANCE} m (less redundant data)</li>
 * </ul>
 * A change of serving cell still always triggers a reading (handled by the parsers).
 */
public final class SmartSampling {

    public static final int NEW_CELL_DISTANCE = 20;
    public static final int WELL_KNOWN_CELL_DISTANCE = 100;
    private static final long WELL_KNOWN_MIN_SAMPLES = 10;
    // GPS reports a speed below this while parked; position drift then isn't real movement
    private static final float STATIONARY_SPEED = 0.5f; // m/s (1.8 km/h)
    private static final int CACHE_SIZE = 500;
    private static final long UNKNOWN_COUNTRY = Long.MIN_VALUE;

    private static final Map<String, Long> samplesCache = new LinkedHashMap<String, Long>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > CACHE_SIZE;
        }
    };
    private static Set<Integer> downloadedMccs;
    private static SQLiteStatement samplesQuery;

    private SmartSampling() {
    }

    /**
     * Call when OpenCelliD data changed.
     */
    public static synchronized void invalidate() {
        samplesCache.clear();
        downloadedMccs = null;
        if (samplesQuery != null) {
            samplesQuery.close();
            samplesQuery = null;
        }
    }

    public static boolean isEnabled() {
        return MyApplication.getPreferencesProvider().isSmartSamplingEnabled();
    }

    /**
     * @param defaultDistance distance used without smart sampling
     * @param mainCells       serving cells of the current reading
     */
    public static synchronized int getMinDistance(int defaultDistance, List<Cell> mainCells) {
        if (!isEnabled() || mainCells == null || mainCells.isEmpty())
            return defaultDistance;
        try {
            boolean allWellKnown = true;
            for (Cell cell : mainCells) {
                long samples = getSamples(cell);
                if (samples == -1) {
                    Timber.d("getMinDistance(): Cell new to OpenCelliD, sampling every %s m", NEW_CELL_DISTANCE);
                    return NEW_CELL_DISTANCE;
                }
                if (samples == UNKNOWN_COUNTRY || samples < WELL_KNOWN_MIN_SAMPLES)
                    allWellKnown = false;
            }
            return allWellKnown ? WELL_KNOWN_CELL_DISTANCE : defaultDistance;
        } catch (Exception ex) {
            Timber.w(ex, "getMinDistance(): Falling back to default distance");
            return defaultDistance;
        }
    }

    /**
     * True when the phone is not moving, so a position jump is GPS drift rather than travel.
     */
    public static boolean isStationary(Location location) {
        return isEnabled() && location != null && location.hasSpeed() && location.getSpeed() < STATIONARY_SPEED;
    }

    private static long getSamples(Cell cell) {
        if (!isValid(cell))
            return UNKNOWN_COUNTRY;
        if (downloadedMccs == null)
            downloadedMccs = OcidCellsDatabase.getInstance(MyApplication.getApplication()).getDownloadedMccs();
        if (!downloadedMccs.contains(cell.getMcc()))
            return UNKNOWN_COUNTRY;
        String key = cell.getMcc() + ":" + cell.getMnc() + ":" + cell.getLac() + ":" + cell.getCid();
        Long cached = samplesCache.get(key);
        if (cached != null)
            return cached;
        if (samplesQuery == null)
            samplesQuery = OcidCellsDatabase.getInstance(MyApplication.getApplication()).prepareSamplesQuery();
        long samples = OcidCellsDatabase.getInstance(MyApplication.getApplication())
                .getSamples(samplesQuery, cell.getMcc(), cell.getMnc(), cell.getLac(), cell.getCid());
        samplesCache.put(key, samples);
        return samples;
    }

    private static boolean isValid(Cell cell) {
        return cell.getMcc() != Integer.MAX_VALUE && cell.getMnc() != Integer.MAX_VALUE
                && cell.getLac() != Integer.MAX_VALUE
                && cell.getCid() != Integer.MAX_VALUE && cell.getCid() != Long.MAX_VALUE;
    }
}
