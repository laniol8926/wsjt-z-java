package com.wsjtz.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/**
 * The scrolling colour-gradient half of {@link WaterfallActivity}'s Wide
 * Graph: one row per committed {@link WaterfallData} slot, newest row at
 * the bottom, older rows scroll up. Tapping picks a frequency -- same
 * "choose a clear spot to answer on" job the real waterfall does. History
 * itself lives in {@link WaterfallData} (so it survives this view being
 * destroyed/recreated); this class is just the bitmap renderer, replayed
 * from that data on {@link #replayFrom}.
 */
public final class WaterfallView extends View {
    private static final int[] DEFAULT_HEAT_LUT = buildDefaultHeatLut();

    private double maxHz = 3000.0;
    private int totalBins;
    private double[][] rows; // circular buffer, [HISTORY_ROWS][totalBins]
    private int nextRow;
    private int filledRows;
    private Bitmap bitmap;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint rxPaint = new Paint();
    private final Paint txPaint = new Paint();
    private IntConsumer onFrequencySelected;

    private float zero = 0f; // -0.5..+0.5
    private float gain = 1f; // 0.2..5.0

    private int binsPerPixel = 2;
    private int startHz = 0;
    private int[] paletteLut = DEFAULT_HEAT_LUT;

    private boolean barsEnabled;
    private Integer rxFreqHz;
    private Integer txFreqHz;
    private boolean transmitting;

    public WaterfallView(Context context, AttributeSet attrs) {
        super(context, attrs);
        rxPaint.setColor(Color.GREEN);
        rxPaint.setStrokeWidth(2f);
        txPaint.setColor(Color.RED);
        txPaint.setStrokeWidth(2f);
    }

    void setOnFrequencySelected(IntConsumer listener) {
        this.onFrequencySelected = listener;
    }

    /** @param zero -0.5..+0.5 (shifts the black point), @param gain 0.2..5.0 (contrast multiplier), both centered at a neutral 0f/1f default. */
    void setZeroAndGain(float zero, float gain) {
        this.zero = zero;
        this.gain = gain;
        redrawBitmap();
        invalidate();
    }

    /** bppSpinBox/fStartSpinBox: pans/zooms the displayed span without touching the underlying full-resolution data. */
    void setFreqWindow(int startHz, int binsPerPixel) {
        this.startHz = Math.max(0, startHz);
        this.binsPerPixel = Math.max(1, binsPerPixel);
        bitmap = null; // size depends on the window -- recreated on next redraw
        redrawBitmap();
        invalidate();
    }

    void setPalette(int[] lut256) {
        this.paletteLut = lut256;
        redrawBitmap();
        invalidate();
    }

    /** cbBars: "Display Rx/Tx bars". This port has one frequency concept (Tx uses the same frequency as Rx), so the two bars coincide except for colour: green normally, red while transmitting. */
    void setBars(boolean enabled, Integer rxFreqHz, Integer txFreqHz, boolean transmitting) {
        this.barsEnabled = enabled;
        this.rxFreqHz = rxFreqHz;
        this.txFreqHz = txFreqHz;
        this.transmitting = transmitting;
        invalidate();
    }

    /** Resets the scrolling history -- pbClear/cbClear both end up here. */
    void clear() {
        nextRow = 0;
        filledRows = 0;
        invalidate();
    }

    /** Must be called once before the first {@link #pushRow} (sets bin count). */
    void configure(double maxHz) {
        this.maxHz = maxHz;
        totalBins = WaterfallSpectrum.binsFor(maxHz);
        rows = new double[WaterfallData.HISTORY_ROWS][totalBins];
        bitmap = null;
        nextRow = 0;
        filledRows = 0;
    }

    /** Rebuilds history from whatever {@link WaterfallData} already has (e.g. on (re)opening the screen), then starts tracking it live. */
    void replayFrom(WaterfallData data) {
        clear();
        data.replayInto(this::pushRow);
    }

    /** Appends one new row of dB values (bin count must match {@link #configure}). */
    void pushRow(double[] db) {
        if (rows == null || db.length != totalBins) {
            configure(maxHz);
        }
        rows[nextRow] = db;
        nextRow = (nextRow + 1) % WaterfallData.HISTORY_ROWS;
        filledRows = Math.min(filledRows + 1, WaterfallData.HISTORY_ROWS);
        redrawBitmap();
        invalidate();
    }

    private void redrawBitmap() {
        if (filledRows == 0 || totalBins == 0) {
            return;
        }
        int startBin = Math.min(totalBins - 1, (int) Math.round(startHz / WaterfallSpectrum.BIN_HZ));
        int availableBins = totalBins - startBin;
        int outCols = Math.max(1, availableBins / binsPerPixel);

        if (bitmap == null || bitmap.getWidth() != outCols) {
            bitmap = Bitmap.createBitmap(outCols, WaterfallData.HISTORY_ROWS, Bitmap.Config.ARGB_8888);
        }

        // Only the rows actually pushed so far feed the colour range and get
        // drawn -- a never-written row is a raw zero-filled array, and real
        // spectrum power (an uncalibrated FFT-of-raw-PCM sum, often in the
        // tens or hundreds of dB) isn't anywhere near that scale, so mixing
        // the two into one min/max would wash out every real row until the
        // whole history buffer first fills up.
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (int r = 0; r < filledRows; r++) {
            double[] row = rows[sourceRowFor(r)];
            for (int c = 0; c < outCols; c++) {
                double v = binnedValue(row, startBin, c, outCols);
                if (v < min) min = v;
                if (v > max) max = v;
            }
        }
        if (max <= min) {
            max = min + 1;
        }

        int[] pixels = new int[outCols];
        int topGap = WaterfallData.HISTORY_ROWS - filledRows;
        for (int r = 0; r < filledRows; r++) {
            double[] row = rows[sourceRowFor(r)];
            for (int c = 0; c < outCols; c++) {
                double v = binnedValue(row, startBin, c, outCols);
                double t = (v - min) / (max - min); // auto-ranged 0..1
                t = (t - zero) * gain; // user-adjustable black point + contrast on top
                pixels[c] = lutColor(t);
            }
            bitmap.setPixels(pixels, 0, outCols, 0, topGap + r, outCols, 1);
        }
    }

    /** Averages binsPerPixel consecutive source bins into one output column. */
    private double binnedValue(double[] row, int startBin, int col, int outCols) {
        int base = startBin + col * binsPerPixel;
        double sum = 0;
        int count = 0;
        for (int i = 0; i < binsPerPixel && base + i < row.length; i++) {
            sum += row[base + i];
            count++;
        }
        return count == 0 ? row[row.length - 1] : sum / count;
    }

    /** r=0 is the oldest still-valid row, r=filledRows-1 the newest. */
    private int sourceRowFor(int r) {
        return ((nextRow - filledRows + r) % WaterfallData.HISTORY_ROWS + WaterfallData.HISTORY_ROWS) % WaterfallData.HISTORY_ROWS;
    }

    private int lutColor(double t) {
        int idx = (int) Math.round(Math.max(0, Math.min(1, t)) * (paletteLut.length - 1));
        return 0xFF000000 | paletteLut[idx];
    }

    /** Fallback LUT (blue -> green -> yellow -> red) used only until a real palette is loaded via {@link #setPalette}. */
    private static int[] buildDefaultHeatLut() {
        int[] lut = new int[256];
        for (int i = 0; i < 256; i++) {
            float v = i / 255f;
            int r, g, b;
            if (v < 0.33f) {
                float s = v / 0.33f;
                r = 0;
                g = 0;
                b = (int) (255 * s);
            } else if (v < 0.66f) {
                float s = (v - 0.33f) / 0.33f;
                r = (int) (255 * s);
                g = (int) (255 * s);
                b = (int) (255 * (1 - s));
            } else {
                float s = (v - 0.66f) / 0.34f;
                r = 255;
                g = (int) (255 * (1 - s));
                b = 0;
            }
            lut[i] = Color.rgb(r, g, b);
        }
        return lut;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap != null) {
            Rect dest = new Rect(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(bitmap, null, dest, bitmapPaint);
        }
        if (barsEnabled && getWidth() > 0) {
            double span = visibleSpanHz();
            if (rxFreqHz != null) {
                drawBar(canvas, rxFreqHz, span, transmitting ? txPaint : rxPaint);
            }
            if (transmitting && txFreqHz != null) {
                drawBar(canvas, txFreqHz, span, txPaint);
            }
        }
    }

    private double visibleSpanHz() {
        return bitmap == null ? maxHz : bitmap.getWidth() * (double) binsPerPixel * WaterfallSpectrum.BIN_HZ;
    }

    private void drawBar(Canvas canvas, int freqHz, double span, Paint paint) {
        float x = (float) ((freqHz - startHz) / span * getWidth());
        if (x >= 0 && x <= getWidth()) {
            canvas.drawLine(x, 0, x, getHeight(), paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN && getWidth() > 0) {
            double span = visibleSpanHz();
            int freqHz = startHz + (int) Math.round(event.getX() / getWidth() * span);
            freqHz = Math.max(0, Math.min((int) maxHz, freqHz));
            if (onFrequencySelected != null) {
                onFrequencySelected.accept(freqHz);
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
