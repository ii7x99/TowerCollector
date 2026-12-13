/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.map;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.Projection;
import org.osmdroid.views.overlay.Overlay;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Gap map: shaded circles where OpenCelliD already knows a cell (radius = its estimated range,
 * colored by network type) and red dots for your cells that OpenCelliD doesn't have yet.
 * Blank map between circles = areas worth driving through.
 */
public class OcidCoverageOverlay extends Overlay {

    private static final int MIN_RANGE_METERS = 150;
    private static final int MAX_RANGE_METERS = 3000;
    private static final int AREA_ALPHA = 38;

    private final float density;
    private final Paint lteCoverage = coveragePaint(Color.rgb(30, 136, 229));
    private final Paint nrCoverage = coveragePaint(Color.rgb(142, 36, 170));
    private final Paint umtsCoverage = coveragePaint(Color.rgb(67, 160, 71));
    private final Paint gsmCoverage = coveragePaint(Color.rgb(251, 140, 0));
    private final Paint otherCoverage = coveragePaint(Color.rgb(117, 117, 117));
    private final Paint newCellFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint newCellStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Point point = new Point();

    private volatile List<KnownCell> knownCells = Collections.emptyList();
    private volatile List<GeoPoint> newCells = Collections.emptyList();

    public OcidCoverageOverlay(float density) {
        this.density = density;
        newCellFill.setStyle(Paint.Style.FILL);
        newCellFill.setColor(Color.rgb(229, 57, 53));
        newCellStroke.setStyle(Paint.Style.STROKE);
        newCellStroke.setColor(Color.WHITE);
        newCellStroke.setStrokeWidth(2 * density);
    }

    private static Paint coveragePaint(int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setAlpha(AREA_ALPHA);
        return paint;
    }

    /**
     * Prepares data off the UI thread; call {@link #setData} with the result on the UI thread.
     */
    public static List<KnownCell> toKnownCells(List<OcidCellsDatabase.OcidCell> cells) {
        List<KnownCell> result = new ArrayList<>(cells.size());
        for (OcidCellsDatabase.OcidCell c : cells) {
            int range = Math.max(MIN_RANGE_METERS, Math.min(MAX_RANGE_METERS, c.range));
            result.add(new KnownCell(new GeoPoint(c.lat, c.lon), range, c.radio));
        }
        return result;
    }

    public void setData(List<KnownCell> knownCells, List<GeoPoint> newCells) {
        this.knownCells = knownCells != null ? knownCells : Collections.<KnownCell>emptyList();
        this.newCells = newCells != null ? newCells : Collections.<GeoPoint>emptyList();
    }

    public int getNewCellsCount() {
        return newCells.size();
    }

    @Override
    public void draw(Canvas canvas, Projection projection) {
        if (!isEnabled())
            return;
        float minRadius = 3 * density;
        for (KnownCell cell : knownCells) {
            projection.toPixels(cell.position, point);
            float radius = Math.max(minRadius, projection.metersToPixels(cell.rangeMeters));
            canvas.drawCircle(point.x, point.y, radius, paintFor(cell.radio));
        }
        float dotRadius = 5 * density;
        for (GeoPoint position : newCells) {
            projection.toPixels(position, point);
            canvas.drawCircle(point.x, point.y, dotRadius, newCellFill);
            canvas.drawCircle(point.x, point.y, dotRadius, newCellStroke);
        }
    }

    private Paint paintFor(String radio) {
        if (radio == null)
            return otherCoverage;
        switch (radio) {
            case "LTE":
                return lteCoverage;
            case "NR":
                return nrCoverage;
            case "UMTS":
                return umtsCoverage;
            case "GSM":
                return gsmCoverage;
            default:
                return otherCoverage;
        }
    }

    public static class KnownCell {
        final GeoPoint position;
        final int rangeMeters;
        final String radio;

        KnownCell(GeoPoint position, int rangeMeters, String radio) {
            this.position = position;
            this.rangeMeters = rangeMeters;
            this.radio = radio;
        }
    }
}
