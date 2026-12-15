/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package info.zamojski.soft.towercollector.controls;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.List;

import info.zamojski.soft.towercollector.enums.NetworkGroup;
import info.zamojski.soft.towercollector.stats.SignalAnalysis;

/**
 * Simple scatter plot of signal strength (dBm, y) versus distance from the tower (metres, x),
 * coloured by network generation. Drawn directly on a Canvas, no chart library.
 */
public class ScatterChartView extends View {

    private static final float X_MAX_METERS = 5000f;
    private static final int Y_MIN_DBM = -125;
    private static final int Y_MAX_DBM = -40;

    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private List<SignalAnalysis.Pair> points;
    private float density;

    public ScatterChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        axisPaint.setColor(0x80888888);
        axisPaint.setStrokeWidth(1.5f * density);
        gridPaint.setColor(0x33888888);
        gridPaint.setStrokeWidth(1f * density);
        textPaint.setColor(0x99888888);
        textPaint.setTextSize(10 * density);
        pointPaint.setStyle(Paint.Style.FILL);
    }

    public void setPoints(List<SignalAnalysis.Pair> points) {
        this.points = points;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = (int) (260 * density);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = 42 * density, right = getWidth() - 10 * density;
        float top = 10 * density, bottom = getHeight() - 26 * density;

        // y gridlines + labels every 15 dBm
        for (int dbm = Y_MAX_DBM; dbm >= Y_MIN_DBM; dbm -= 15) {
            float y = mapY(dbm, top, bottom);
            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText(dbm + "", 4 * density, y + 3.5f * density, textPaint);
        }
        // x gridlines + labels every 1 km
        for (int m = 0; m <= (int) X_MAX_METERS; m += 1000) {
            float x = mapX(m, left, right);
            canvas.drawLine(x, top, x, bottom, gridPaint);
            canvas.drawText((m / 1000) + "km", x - 6 * density, bottom + 16 * density, textPaint);
        }
        // axes
        canvas.drawLine(left, top, left, bottom, axisPaint);
        canvas.drawLine(left, bottom, right, bottom, axisPaint);

        if (points == null || points.isEmpty())
            return;

        float radius = 2.2f * density;
        // cap drawn points for performance; sample evenly if there are very many
        int n = points.size();
        int step = Math.max(1, n / 4000);
        for (int i = 0; i < n; i += step) {
            SignalAnalysis.Pair p = points.get(i);
            float x = mapX(Math.min(p.distanceMeters, X_MAX_METERS), left, right);
            float y = mapY(clamp(p.dbm, Y_MIN_DBM, Y_MAX_DBM), top, bottom);
            pointPaint.setColor(colorFor(p.netValue));
            pointPaint.setAlpha(140);
            canvas.drawCircle(x, y, radius, pointPaint);
        }
    }

    private float mapX(float meters, float left, float right) {
        return left + (meters / X_MAX_METERS) * (right - left);
    }

    private float mapY(float dbm, float top, float bottom) {
        float frac = (dbm - Y_MIN_DBM) / (float) (Y_MAX_DBM - Y_MIN_DBM);
        return bottom - frac * (bottom - top);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public static int colorFor(int netValue) {
        switch (NetworkGroup.fromValue(netValue)) {
            case Nr: return Color.rgb(176, 108, 245);   // 5G
            case Lte: return Color.rgb(59, 130, 246);    // 4G
            case Wcdma:
            case Tdscdma: return Color.rgb(34, 197, 94); // 3G
            case Gsm: return Color.rgb(245, 158, 11);    // 2G
            default: return Color.rgb(120, 144, 160);
        }
    }
}
