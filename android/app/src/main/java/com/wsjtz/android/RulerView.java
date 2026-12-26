package com.wsjtz.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * Real app's Wide Graph frequency scale: a white strip above the waterfall/spectrum curve
 * (CPlotter::DrawOverlay's m_ScalePixmap) with tick marks and frequency labels, redrawn with a
 * division spacing (10/20/50/100/200/500 Hz) chosen from the currently visible span -- same
 * thresholds as the real app's own m_freqPerDiv logic -- so it stays readable whether zoomed
 * into a 100 Hz window or showing the whole 0-3000 Hz passband. This was missing entirely from
 * this port before: {@link WaterfallView}/{@link SpectrumCurveView} only ever drew the graph
 * itself, with no axis at all. Kept in sync with those two views' own Start Hz/Bins-per-Pixel
 * window via the same {@link #setFreqWindow} call WaterfallActivity already makes on them.
 */
public final class RulerView extends View {
    private final Paint tickPaint = new Paint();
    private final Paint textPaint = new Paint();

    private int startHz;
    private int binsPerPixel = 2;
    private double maxHz = 3000.0;

    public RulerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setBackgroundColor(Color.WHITE);
        tickPaint.setColor(Color.BLACK);
        tickPaint.setStrokeWidth(2f);
        textPaint.setColor(Color.BLACK);
        textPaint.setTextSize(28f);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    void configure(double maxHz) {
        this.maxHz = maxHz;
    }

    /** bppSpinBox/fStartSpinBox, same window {@link WaterfallView}/{@link SpectrumCurveView} use. */
    void setFreqWindow(int startHz, int binsPerPixel) {
        this.startHz = Math.max(0, startHz);
        this.binsPerPixel = Math.max(1, binsPerPixel);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0) {
            return;
        }

        double hzPerPixel = binsPerPixel * WaterfallSpectrum.BIN_HZ;
        double visibleSpanHz = width * hzPerPixel;

        // Same division-spacing thresholds as the real app's CPlotter::DrawOverlay.
        double freqPerDiv = 10;
        if (visibleSpanHz > 100) freqPerDiv = 20;
        if (visibleSpanHz > 250) freqPerDiv = 50;
        if (visibleSpanHz > 500) freqPerDiv = 100;
        if (visibleSpanHz > 1000) freqPerDiv = 200;
        if (visibleSpanHz > 2500) freqPerDiv = 500;

        double pixelsPerDiv = freqPerDiv / hzPerPixel;
        double firstDivHz = Math.ceil(startHz / freqPerDiv) * freqPerDiv;
        double maxVisibleHz = Math.min(maxHz, startHz + visibleSpanHz);

        for (double hz = firstDivHz; hz <= maxVisibleHz; hz += freqPerDiv) {
            float x = (float) ((hz - startHz) / hzPerPixel);
            canvas.drawLine(x, height * 0.4f, x, height, tickPaint);
            if (x > 24 && x < width - 24) {
                canvas.drawText(String.valueOf((int) hz), x, height * 0.75f, textPaint);
            }
        }

        // Minor ticks (5 per division, matching the real app's default), unlabelled.
        double minorStepHz = freqPerDiv / 5.0;
        for (double hz = firstDivHz - freqPerDiv; hz <= maxVisibleHz; hz += minorStepHz) {
            if (hz < startHz) continue;
            float x = (float) ((hz - startHz) / hzPerPixel);
            canvas.drawLine(x, height * 0.7f, x, height, tickPaint);
        }
    }
}
