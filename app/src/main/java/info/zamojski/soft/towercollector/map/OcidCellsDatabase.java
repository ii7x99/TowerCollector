/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.map;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import info.zamojski.soft.towercollector.model.Boundaries;
import timber.log.Timber;

/**
 * Local copy of OpenCelliD's known cells for selected countries (MCCs), used to draw coverage
 * on the map and to tell which of your cells are not in OpenCelliD yet.
 * Kept in its own database file so the measurements database is never touched.
 */
public class OcidCellsDatabase {

    private static final String DATABASE_NAME = "ocid_cells.db";
    private static final int DATABASE_VERSION = 1;

    private static final String TABLE_CELLS = "cells";
    private static final String TABLE_DOWNLOADS = "downloads";

    private static volatile OcidCellsDatabase instance;
    private final Helper helper;

    public static OcidCellsDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (OcidCellsDatabase.class) {
                if (instance == null)
                    instance = new OcidCellsDatabase(context.getApplicationContext());
            }
        }
        return instance;
    }

    private OcidCellsDatabase(Context context) {
        helper = new Helper(context);
    }

    /**
     * Replaces all cells of the given MCC with the content of an OpenCelliD country file
     * (gzipped CSV: radio,mcc,net,area,cell,unit,lon,lat,range,samples,changeable,created,updated,averageSignal).
     *
     * @return number of imported cells
     */
    public int importCountryFile(int mcc, InputStream gzippedCsv) throws IOException {
        SQLiteDatabase db = helper.getWritableDatabase();
        int count = 0;
        db.beginTransaction();
        try {
            db.delete(TABLE_CELLS, "mcc = ?", new String[]{String.valueOf(mcc)});
            SQLiteStatement insert = db.compileStatement("INSERT OR REPLACE INTO " + TABLE_CELLS
                    + " (radio, mcc, mnc, area, cell, lat, lon, range, samples) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)");
            BufferedReader reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(gzippedCsv), StandardCharsets.UTF_8), 1 << 16);
            String line;
            while ((line = reader.readLine()) != null) {
                String[] f = line.split(",", -1);
                if (f.length < 10 || f[0].equalsIgnoreCase("radio"))
                    continue; // header or malformed
                try {
                    insert.bindString(1, f[0]);
                    insert.bindLong(2, Long.parseLong(f[1]));
                    insert.bindLong(3, Long.parseLong(f[2]));
                    insert.bindLong(4, Long.parseLong(f[3]));
                    insert.bindLong(5, Long.parseLong(f[4]));
                    insert.bindDouble(6, Double.parseDouble(f[7]));
                    insert.bindDouble(7, Double.parseDouble(f[6]));
                    insert.bindLong(8, (long) Double.parseDouble(f[8]));
                    insert.bindLong(9, (long) Double.parseDouble(f[9]));
                    insert.executeInsert();
                    insert.clearBindings();
                    count++;
                } catch (NumberFormatException ex) {
                    // skip bad row
                }
            }
            db.execSQL("INSERT OR REPLACE INTO " + TABLE_DOWNLOADS + " (mcc, downloaded_at, cell_count) VALUES (?, ?, ?)",
                    new Object[]{mcc, System.currentTimeMillis(), count});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        Timber.d("importCountryFile(): Imported %s cells for MCC %s", count, mcc);
        return count;
    }

    public List<OcidCell> getCellsInArea(Boundaries b, int limit) {
        List<OcidCell> result = new ArrayList<>();
        SQLiteDatabase db = helper.getReadableDatabase();
        // biggest sample counts first, so a capped result keeps the most reliable cells
        try (Cursor c = db.rawQuery("SELECT radio, lat, lon, range FROM " + TABLE_CELLS
                        + " WHERE lat > ? AND lat < ? AND lon > ? AND lon < ? ORDER BY samples DESC LIMIT " + limit,
                new String[]{String.valueOf(b.getMinLat()), String.valueOf(b.getMaxLat()), String.valueOf(b.getMinLon()), String.valueOf(b.getMaxLon())})) {
            while (c.moveToNext()) {
                result.add(new OcidCell(c.getString(0), c.getDouble(1), c.getDouble(2), c.getInt(3)));
            }
        }
        return result;
    }

    public boolean containsCell(SQLiteStatement query, long mcc, long mnc, long area, long cell) {
        query.bindLong(1, mcc);
        query.bindLong(2, mnc);
        query.bindLong(3, area);
        query.bindLong(4, cell);
        return query.simpleQueryForLong() > 0;
    }

    /**
     * Prepared statement for {@link #containsCell}; close it when done.
     */
    public SQLiteStatement prepareContainsQuery() {
        return helper.getReadableDatabase().compileStatement("SELECT COUNT(*) FROM " + TABLE_CELLS
                + " WHERE mcc = ? AND mnc = ? AND area = ? AND cell = ?");
    }

    /**
     * Prepared statements for {@link #getCellPosition}; close them when done.
     */
    public SQLiteStatement preparePositionLatQuery() {
        return helper.getReadableDatabase().compileStatement("SELECT lat FROM " + TABLE_CELLS
                + " WHERE mcc = ? AND mnc = ? AND area = ? AND cell = ? LIMIT 1");
    }

    public SQLiteStatement preparePositionLonQuery() {
        return helper.getReadableDatabase().compileStatement("SELECT lon FROM " + TABLE_CELLS
                + " WHERE mcc = ? AND mnc = ? AND area = ? AND cell = ? LIMIT 1");
    }

    /**
     * @return {lat, lon} of the cell in OpenCelliD, or null when it is not present.
     */
    public double[] getCellPosition(SQLiteStatement latQuery, SQLiteStatement lonQuery, long mcc, long mnc, long area, long cell) {
        try {
            bindCellKey(latQuery, mcc, mnc, area, cell);
            String lat = latQuery.simpleQueryForString();
            bindCellKey(lonQuery, mcc, mnc, area, cell);
            String lon = lonQuery.simpleQueryForString();
            return new double[]{Double.parseDouble(lat), Double.parseDouble(lon)};
        } catch (android.database.sqlite.SQLiteDoneException | NumberFormatException e) {
            return null; // not in OpenCelliD
        }
    }

    private static void bindCellKey(SQLiteStatement q, long mcc, long mnc, long area, long cell) {
        q.bindLong(1, mcc);
        q.bindLong(2, mnc);
        q.bindLong(3, area);
        q.bindLong(4, cell);
    }

    /**
     * Prepared statement for {@link #getSamples}; close it when done.
     */
    public SQLiteStatement prepareSamplesQuery() {
        return helper.getReadableDatabase().compileStatement("SELECT COALESCE(MAX(samples), -1) FROM " + TABLE_CELLS
                + " WHERE mcc = ? AND mnc = ? AND area = ? AND cell = ?");
    }

    /**
     * @return OpenCelliD sample count for the cell, or -1 when OpenCelliD doesn't know it
     */
    public long getSamples(SQLiteStatement query, long mcc, long mnc, long area, long cell) {
        query.bindLong(1, mcc);
        query.bindLong(2, mnc);
        query.bindLong(3, area);
        query.bindLong(4, cell);
        return query.simpleQueryForLong();
    }

    /**
     * Countries (MCCs) that have been downloaded - only cells of these can be called "new".
     */
    public Set<Integer> getDownloadedMccs() {
        Set<Integer> result = new HashSet<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery("SELECT mcc FROM " + TABLE_DOWNLOADS, null)) {
            while (c.moveToNext())
                result.add(c.getInt(0));
        }
        return result;
    }

    public List<DownloadInfo> getDownloads() {
        List<DownloadInfo> result = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery("SELECT mcc, downloaded_at, cell_count FROM " + TABLE_DOWNLOADS + " ORDER BY mcc", null)) {
            while (c.moveToNext())
                result.add(new DownloadInfo(c.getInt(0), c.getLong(1), c.getInt(2)));
        }
        return result;
    }

    public static class OcidCell {
        public final String radio;
        public final double lat;
        public final double lon;
        public final int range;

        OcidCell(String radio, double lat, double lon, int range) {
            this.radio = radio;
            this.lat = lat;
            this.lon = lon;
            this.range = range;
        }
    }

    public static class DownloadInfo {
        public final int mcc;
        public final long downloadedAt;
        public final int cellCount;

        DownloadInfo(int mcc, long downloadedAt, int cellCount) {
            this.mcc = mcc;
            this.downloadedAt = downloadedAt;
            this.cellCount = cellCount;
        }
    }

    private static class Helper extends SQLiteOpenHelper {

        Helper(Context context) {
            super(context, DATABASE_NAME, null, DATABASE_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE_CELLS + " ("
                    + "radio TEXT NOT NULL, mcc INTEGER NOT NULL, mnc INTEGER NOT NULL, area INTEGER NOT NULL, cell INTEGER NOT NULL, "
                    + "lat REAL NOT NULL, lon REAL NOT NULL, range INTEGER NOT NULL, samples INTEGER NOT NULL, "
                    + "PRIMARY KEY (mcc, mnc, area, cell, radio))");
            db.execSQL("CREATE INDEX IX_cells_lat_lon ON " + TABLE_CELLS + " (lat, lon)");
            db.execSQL("CREATE TABLE " + TABLE_DOWNLOADS + " (mcc INTEGER PRIMARY KEY NOT NULL, downloaded_at INTEGER NOT NULL, cell_count INTEGER NOT NULL)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // cached data only - safe to rebuild
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_CELLS);
            db.execSQL("DROP TABLE IF EXISTS " + TABLE_DOWNLOADS);
            onCreate(db);
        }
    }
}
