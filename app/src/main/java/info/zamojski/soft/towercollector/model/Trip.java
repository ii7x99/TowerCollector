/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.model;

import info.zamojski.soft.towercollector.enums.NetworkGroup;

/**
 * One collecting session (a "trip"): when it ran, how far, and what it collected.
 * Network counts are indexed by {@link NetworkGroup#getValue()} (0..6).
 */
public class Trip {

    private long id;
    private long startAt;
    private long endAt;
    private int measurements;
    private double distanceMeters;
    private int newCells;
    private int operators;
    private final int[] netCounts = new int[7];

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getStartAt() { return startAt; }
    public void setStartAt(long startAt) { this.startAt = startAt; }

    public long getEndAt() { return endAt; }
    public void setEndAt(long endAt) { this.endAt = endAt; }

    public long getDurationMillis() { return Math.max(0, endAt - startAt); }

    public int getMeasurements() { return measurements; }
    public void setMeasurements(int measurements) { this.measurements = measurements; }

    public double getDistanceMeters() { return distanceMeters; }
    public void setDistanceMeters(double distanceMeters) { this.distanceMeters = distanceMeters; }

    public int getNewCells() { return newCells; }
    public void setNewCells(int newCells) { this.newCells = newCells; }

    public int getOperators() { return operators; }
    public void setOperators(int operators) { this.operators = operators; }

    public int[] getNetCounts() { return netCounts; }

    public void setNetCount(NetworkGroup group, int count) {
        netCounts[group.getValue()] = count;
    }

    public int getNetCount(NetworkGroup group) {
        return netCounts[group.getValue()];
    }

    /** Serializes the network counts as "value:count;..." for storage. */
    public String serializeNetCounts() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < netCounts.length; i++) {
            if (netCounts[i] > 0) {
                if (sb.length() > 0) sb.append(';');
                sb.append(i).append(':').append(netCounts[i]);
            }
        }
        return sb.toString();
    }

    public void parseNetCounts(String serialized) {
        if (serialized == null || serialized.isEmpty())
            return;
        for (String pair : serialized.split(";")) {
            String[] kv = pair.split(":");
            if (kv.length == 2) {
                try {
                    int idx = Integer.parseInt(kv[0]);
                    if (idx >= 0 && idx < netCounts.length)
                        netCounts[idx] = Integer.parseInt(kv[1]);
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }
}
