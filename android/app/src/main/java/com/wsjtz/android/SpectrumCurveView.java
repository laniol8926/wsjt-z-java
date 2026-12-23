package com.wsjtz.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/**
 * The "Bars" live-spectrum curve above {@link WaterfallActivity}'s scrolling
 * waterfall -- real app's widePlot drawing the current/cumulative/linear-
 * average/reference spectrum as a line, plus the same Rx/Tx frequency
 * marker bars {@link WaterfallView} draws below it, kept in x-axis sync via
 * the same Start Hz/Bins-per-Pixel window.
 */
public final class SpectrumCurveView extends View {
    /** spec2dComboBox, minus the real app's Q65_Sync/Total Power modes -- genuinely inapplicable here (no Q65 mode, no total-power strip chart equivalent). */
    enum Source { CURRENT, CUMULATIVE, LINEAR_AVG, REFERENCE }

    private final Paint linePaint = new Paint();
    private final Paint rxPaint = new Paint();
    private final Paint txPaint = new Paint();
    private final Path path = new Path();

    private double[] displayRow = new double[0];
    private double maxHz = 3000.0;
    private int startHz;
    private int binsPerPixel = 2;

    private float zero = 0f;
    private float gain = 1f;

    private boolean barsEnabled;
    private Integer rxFreqHz;
    private Integer txFreqHz;
    private boolean transmitting;

    private IntConsumer onFrequencySelected;

    public SpectrumCurveView(Context context, AttributeSet attrs) {
        super(context, attrs);
        linePaint.setColor(Color.CYAN);
        linePaint.setStrokeWidth(2f);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setAntiAlias(true);
        rxPaint.setColor(Color.GREEN);
        rxPaint.setStrokeWidth(2f);
        txPaint.setColor(Color.RED);
        txPaint.setStrokeWidth(2f);
    }

    void configure(double maxHz) {
        this.maxHz = maxHz;
    }

    /** Real app's widePlot is one combined widget: clicking the curve picks a frequency exactly the same as clicking the waterfall below it. */
    void setOnFrequencySelected(IntConsumer listener) {
        this.onFrequencySelected = listener;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN && getWidth() > 0 && onFrequencySelected != null) {
            double span = visibleSpanHz();
            int freqHz = startHz + (int) Math.round(event.getX() / getWidth() * span);
            freqHz = Math.max(0, Math.min((int) maxHz, freqHz));
            onFrequencySelected.accept(freqHz);
            return true;
        }
        return super.onTouchEvent(event);
    }

    void setFreqWindow(int startHz, int binsPerPixel) {
        this.startHz = Math.max(0, startHz);
        this.binsPerPixel = Math.max(1, binsPerPixel);
        invalidate();
    }

    void setZeroAndGain(float zero, float gain) {
        this.zero = zero;
        this.gain = gain;
        invalidate();
    }

    void setBars(boolean enabled, Integer rxFreqHz, Integer txFreqHz, boolean transmitting) {
        this.barsEnabled = enabled;
        this.rxFreqHz = rxFreqHz;
        this.txFreqHz = txFreqHz;
        this.transmitting = transmitting;
        invalidate();
    }

    /** Called with whatever {@link WaterfallData} row the current Ref Spec/Flatten/Smooth settings select -- see {@code WaterfallActivity.refreshSpectrumCurve()}. */
    void setRow(double[] db) {
        this.displayRow = db;
        invalidate();
    }

    private double visibleSpanHz() {
        if (displayRow.length == 0) {
            return maxHz;
        }
        int availableBins = Math.max(1, displayRow.length - Math.min(displayRow.length - 1, (int) Math.round(startHz / WaterfallSpectrum.BIN_HZ)));
        int outCols = Math.max(1, availableBins / binsPerPixel);
        return outCols * (double) binsPerPixel * WaterfallSpectrum.BIN_HZ;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0 || displayRow.length == 0) {
            return;
        }

        int startBin = Math.min(displayRow.length - 1, (int) Math.round(startHz / WaterfallSpectrum.BIN_HZ));
        int availableBins = displayRow.length - startBin;
        int outCols = Math.max(1, availableBins / binsPerPixel);

        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double[] binned = new double[outCols];
        for (int c = 0; c < outCols; c++) {
            int base = startBin + c * binsPerPixel;
            double sum = 0;
            int count = 0;
            for (int i = 0; i < binsPerPixel && base + i < displayRow.length; i++) {
                sum += displayRow[base + i];
                count++;
            }
            binned[c] = count == 0 ? displayRow[displayRow.length - 1] : sum / count;
            if (binned[c] < min) min = binned[c];
            if (binned[c] > max) max = binned[c];
        }
        if (max <= min) {
            max = min + 1;
        }

        path.reset();
        for (int c = 0; c < outCols; c++) {
            double t = (binned[c] - min) / (max - min);
            t = (t - zero) * gain;
            t = Math.max(0, Math.min(1, t));
            float x = width * (c / (float) outCols);
            float y = height * (1f - (float) t);
            if (c == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        canvas.drawPath(path, linePaint);

        if (barsEnabled) {
            double span = visibleSpanHz();
            if (rxFreqHz != null) {
                drawBar(canvas, rxFreqHz, span, transmitting ? txPaint : rxPaint);
            }
            if (transmitting && txFreqHz != null) {
                drawBar(canvas, txFreqHz, span, txPaint);
            }
        }
    }

    private void drawBar(Canvas canvas, int freqHz, double span, Paint paint) {
        float x = (float) ((freqHz - startHz) / span * getWidth());
        if (x >= 0 && x <= getWidth()) {
            canvas.drawLine(x, 0, x, getHeight(), paint);
        }
    }
}
