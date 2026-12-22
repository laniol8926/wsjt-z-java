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
 * View > Waterfall: a scrolling spectrum display -- real app's WideGraph,
 * condensed into one embeddable strip rather than a separate window (there's
 * no room for a second window on a phone). One row per decode slot (pushed
 * by SlotCaptureEngine's waterfall listener), newest row at the bottom,
 * older rows scroll up. Tapping picks a frequency -- this is how you (1) see
 * what's active across the passband and (2) choose a clear spot to answer
 * on, same two jobs the real waterfall does, just without its own separate
 * Rx-frequency-drag-handle widgetry.
 */
public final class WaterfallView extends View {
    private static final int HISTORY_ROWS = 120;

    private double maxHz = 3000.0;
    private float[][] rows; // circular buffer, [HISTORY_ROWS][bins]
    private int nextRow;
    private int filledRows;
    private Bitmap bitmap;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint markerPaint = new Paint();
    private Integer selectedFreqHz;
    private IntConsumer onFrequencySelected;

    // Real app's zero/gain sliders, applied on top of the auto-ranged
    // min/max below rather than replacing it -- auto-range alone means one
    // strong signal or a noise-floor shift washes out everything else, so
    // these let the user shift the black point (zero) and stretch the
    // contrast (gain) manually, same job the real sliders do.
    private float zero = 0f; // -0.5..+0.5
    private float gain = 1f; // 0.2..5.0

    public WaterfallView(Context context, AttributeSet attrs) {
        super(context, attrs);
        markerPaint.setColor(Color.WHITE);
        markerPaint.setStrokeWidth(2f);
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

    /** Resets the scrolling history -- useful after a Band change, same as the real app clearing its own waterfall on retune. */
    void clear() {
        nextRow = 0;
        filledRows = 0;
        invalidate();
    }

    /** Must be called once before the first {@link #pushRow} (sets bin count). */
    void configure(double maxHz) {
        this.maxHz = maxHz;
        int bins = WaterfallSpectrum.binsFor(maxHz);
        rows = new float[HISTORY_ROWS][bins];
        bitmap = Bitmap.createBitmap(bins, HISTORY_ROWS, Bitmap.Config.ARGB_8888);
        nextRow = 0;
        filledRows = 0;
    }

    /** Appends one new row of dB values (bin count must match {@link #configure}). */
    void pushRow(double[] db) {
        if (rows == null || db.length != rows[0].length) {
            configure(maxHz);
        }
        for (int i = 0; i < db.length; i++) {
            rows[nextRow][i] = (float) db[i];
        }
        nextRow = (nextRow + 1) % HISTORY_ROWS;
        filledRows = Math.min(filledRows + 1, HISTORY_ROWS);
        redrawBitmap();
        invalidate();
    }

    private void redrawBitmap() {
        if (filledRows == 0) {
            return;
        }
        // Only the rows actually pushed so far feed the color range and get
        // drawn -- a never-written row is a raw zero-filled float[], and
        // real spectrum power (an uncalibrated FFT-of-raw-PCM sum, often in
        // the tens or hundreds of dB) isn't anywhere near that scale, so
        // mixing the two into one min/max would wash out every real row
        // until the whole 120-row history buffer first fills up.
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (int r = 0; r < filledRows; r++) {
            float[] row = rows[sourceRowFor(r)];
            for (float v : row) {
                if (v < min) min = v;
                if (v > max) max = v;
            }
        }
        if (max <= min) {
            max = min + 1f;
        }

        int bins = rows[0].length;
        int[] pixels = new int[bins];
        // Oldest valid row at the top of the not-yet-filled gap, newest at
        // the bottom -- leaves the top black/unwritten until history fills.
        int topGap = HISTORY_ROWS - filledRows;
        for (int r = 0; r < filledRows; r++) {
            float[] values = rows[sourceRowFor(r)];
            for (int i = 0; i < bins; i++) {
                float t = (values[i] - min) / (max - min); // auto-ranged 0..1
                t = (t - zero) * gain; // user-adjustable black point + contrast on top
                pixels[i] = heatColor(t);
            }
            bitmap.setPixels(pixels, 0, bins, 0, topGap + r, bins, 1);
        }
    }

    /** r=0 is the oldest still-valid row, r=filledRows-1 the newest. */
    private int sourceRowFor(int r) {
        return ((nextRow - filledRows + r) % HISTORY_ROWS + HISTORY_ROWS) % HISTORY_ROWS;
    }

    /** Blue (quiet) -> green -> yellow -> red (strong), 0..1 input. */
    private static int heatColor(float t) {
        float v = Math.max(0f, Math.min(1f, t));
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
        return Color.rgb(r, g, b);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap != null) {
            Rect dest = new Rect(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(bitmap, null, dest, bitmapPaint);
        }
        if (selectedFreqHz != null && getWidth() > 0) {
            float x = (float) (selectedFreqHz / maxHz * getWidth());
            canvas.drawLine(x, 0, x, getHeight(), markerPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN && getWidth() > 0) {
            int freqHz = (int) Math.round(event.getX() / getWidth() * maxHz);
            freqHz = Math.max(0, Math.min((int) maxHz, freqHz));
            selectedFreqHz = freqHz;
            invalidate();
            if (onFrequencySelected != null) {
                onFrequencySelected.accept(freqHz);
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
