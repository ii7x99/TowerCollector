/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.dao;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

import info.zamojski.soft.towercollector.model.Trip;

/**
 * Stores past collecting sessions (trips). Kept in its own database file so the measurements
 * database schema and its migrations are never touched.
 */
public class TripLogDatabase {

    private static final String DATABASE_NAME = "trip_log.db";
    private static final int DATABASE_VERSION = 1;
    private static final String TABLE = "trips";

    private static volatile TripLogDatabase instance;
    private final Helper helper;

    public static TripLogDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (TripLogDatabase.class) {
                if (instance == null)
                    instance = new TripLogDatabase(context.getApplicationContext());
            }
        }
        return instance;
    }

    private TripLogDatabase(Context context) {
        helper = new Helper(context);
    }

    public long insert(Trip trip) {
        ContentValues v = new ContentValues();
        v.put("start_at", trip.getStartAt());
        v.put("end_at", trip.getEndAt());
        v.put("measurements", trip.getMeasurements());
        v.put("distance_m", trip.getDistanceMeters());
        v.put("new_cells", trip.getNewCells());
        v.put("operators", trip.getOperators());
        v.put("net_counts", trip.serializeNetCounts());
        return helper.getWritableDatabase().insert(TABLE, null, v);
    }

    public List<Trip> getAll() {
        List<Trip> result = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT id, start_at, end_at, measurements, distance_m, new_cells, net_counts, operators FROM " + TABLE
                        + " ORDER BY start_at DESC", null)) {
            while (c.moveToNext()) {
                Trip t = new Trip();
                t.setId(c.getLong(0));
                t.setStartAt(c.getLong(1));
                t.setEndAt(c.getLong(2));
                t.setMeasurements(c.getInt(3));
                t.setDistanceMeters(c.getDouble(4));
                t.setNewCells(c.getInt(5));
                t.parseNetCounts(c.getString(6));
                t.setOperators(c.getInt(7));
                result.add(t);
            }
        }
        return result;
    }

    public int getCount() {
        try (Cursor c = helper.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM " + TABLE, null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public void deleteAll() {
        helper.getWritableDatabase().delete(TABLE, null, null);
    }

    private static class Helper extends SQLiteOpenHelper {
        Helper(Context context) {
            super(context, DATABASE_NAME, null, DATABASE_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE + " ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "start_at INTEGER NOT NULL, end_at INTEGER NOT NULL, "
                    + "measurements INTEGER NOT NULL, distance_m REAL NOT NULL, "
                    + "new_cells INTEGER NOT NULL, net_counts TEXT, operators INTEGER NOT NULL DEFAULT 0)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        }
    }
}
