package com.wsjtz.android;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Process-wide waterfall state -- same singleton shape as
 * {@code RigConnectionHolder}: {@link SlotCaptureEngine}'s rows keep
 * accumulating here regardless of whether {@link WaterfallActivity} is
 * currently open, so closing and reopening it doesn't lose history, the
 * same way the real app's Wide Graph window keeps its data while hidden
 * rather than being destroyed.
 *
 * <p>Owns both the scrolling row history (N-Avg'd per the real app's
 * waterfallAvgSpinBox: "Number of FFTs averaged, controls waterfall
 * scrolling rate") and the 2D spectrum-curve accumulators (cumulative max,
 * linear-average running mean, a frozen reference snapshot) that feed
 * {@code SpectrumCurveView}'s Current/Cumulative/Linear Avg/Reference modes.
 */
final class WaterfallData {
    static final int HISTORY_ROWS = 120;

    private static volatile WaterfallData instance;

    static synchronized WaterfallData get() {
        if (instance == null) {
            instance = new WaterfallData();
        }
        return instance;
    }

    // Package-private rather than private so WaterfallDataTest can exercise a fresh
    // instance directly instead of sharing the process-wide singleton across tests.
    WaterfallData() {}

    interface Listener {
        void onRowPushed(double[] db);

        void onCleared();

        /** Rx/Tx frequency or transmitting state changed -- see {@link #setRxFreqHz}/{@link #setTransmitting}. */
        void onFreqStateChanged();
    }

    private final List<Listener> listeners = new ArrayList<>();
    private IntConsumer frequencySelectedListener;

    private volatile Integer rxFreqHz;
    private volatile Integer txFreqHz;
    private volatile boolean transmitting;

    private double[][] rows;
    private int nextRow;
    private int filledRows;
    private int bins = -1;

    private double[] avgAccumulator;
    private int avgCount;
    private int nAvg = 1;

    private double[] cumulativeMax;
    private double[] linearAvgSum;
    private int linearAvgCount;
    private double[] referenceSnapshot;

    void addListener(Listener listener) {
        listeners.add(listener);
    }

    void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** {@link WaterfallView}'s tap-to-pick-a-frequency callback, routed here so it reaches {@code MainActivity} even while a different screen is foreground. */
    void setFrequencySelectedListener(IntConsumer listener) {
        this.frequencySelectedListener = listener;
    }

    void selectFrequency(int freqHz) {
        if (frequencySelectedListener != null) {
            frequencySelectedListener.accept(freqHz);
        }
    }

    /** Bars overlay's Rx/Tx markers -- this port has one frequency concept, so MainActivity sets both to the same value; kept as separate fields for clarity. */
    void setRxFreqHz(int hz) {
        rxFreqHz = hz;
        notifyFreqStateChanged();
    }

    Integer rxFreqHz() {
        return rxFreqHz;
    }

    void setTxFreqHz(int hz) {
        txFreqHz = hz;
    }

    Integer txFreqHz() {
        return txFreqHz;
    }

    void setTransmitting(boolean value) {
        transmitting = value;
        notifyFreqStateChanged();
    }

    boolean isTransmitting() {
        return transmitting;
    }

    private void notifyFreqStateChanged() {
        for (Listener l : listeners) {
            l.onFreqStateChanged();
        }
    }

    /**
     * Pre-sizes the row/accumulator storage from a known passband width,
     * same reason {@link WaterfallView}/{@code SpectrumCurveView} take an
     * explicit {@code configure(maxHz)} rather than waiting for their first
     * row: without this, {@link #latestRow()} et al. fall back to a
     * degenerate 1-bin array until the engine's first slot completes,
     * which (since the two views would then each compute their own,
     * disagreeing, bin count) desyncs their frequency-axis math and any
     * tap-to-pick-a-frequency done in that window. Safe to call more than
     * once (e.g. on every app start) -- a no-op once sized to the same bin count.
     */
    void configure(double maxHz) {
        int newBins = WaterfallSpectrum.binsFor(maxHz);
        if (bins != newBins) {
            configure(newBins);
        }
    }

    void setNAvg(int n) {
        nAvg = Math.max(1, n);
    }

    int nAvg() {
        return nAvg;
    }

    int bins() {
        return bins;
    }

    int filledRows() {
        return filledRows;
    }

    /** r=0 is the oldest still-valid row, r=filledRows()-1 the newest. */
    double[] rowAt(int r) {
        return rows[((nextRow - filledRows + r) % HISTORY_ROWS + HISTORY_ROWS) % HISTORY_ROWS];
    }

    /** Replays every row currently held, oldest first -- lets a freshly (re)opened view rebuild its own history without losing what accumulated while it wasn't listening. */
    void replayInto(java.util.function.Consumer<double[]> consumer) {
        for (int r = 0; r < filledRows; r++) {
            consumer.accept(rowAt(r));
        }
    }

    /** Called once per slot by {@code SlotCaptureEngine}'s waterfall listener, N-Avg'd down to one committed row every {@link #nAvg} calls. */
    void pushRow(double[] db) {
        if (bins != db.length) {
            configure(db.length);
        }
        for (int i = 0; i < bins; i++) {
            avgAccumulator[i] += db[i];
        }
        avgCount++;
        if (avgCount < nAvg) {
            return;
        }
        double[] row = new double[bins];
        for (int i = 0; i < bins; i++) {
            row[i] = avgAccumulator[i] / avgCount;
        }
        avgAccumulator = new double[bins];
        avgCount = 0;
        commitRow(row);
    }

    private void configure(int newBins) {
        bins = newBins;
        rows = new double[HISTORY_ROWS][bins];
        avgAccumulator = new double[bins];
        avgCount = 0;
        nextRow = 0;
        filledRows = 0;
        cumulativeMax = null;
        linearAvgSum = null;
        linearAvgCount = 0;
        referenceSnapshot = null;
    }

    private void commitRow(double[] row) {
        rows[nextRow] = row;
        nextRow = (nextRow + 1) % HISTORY_ROWS;
        filledRows = Math.min(filledRows + 1, HISTORY_ROWS);
        updateCurveAccumulators(row);
        for (Listener l : listeners) {
            l.onRowPushed(row);
        }
    }

    private void updateCurveAccumulators(double[] row) {
        if (cumulativeMax == null) {
            cumulativeMax = row.clone();
        } else {
            for (int i = 0; i < bins; i++) {
                cumulativeMax[i] = Math.max(cumulativeMax[i], row[i]);
            }
        }
        if (linearAvgSum == null) {
            linearAvgSum = new double[bins];
        }
        for (int i = 0; i < bins; i++) {
            linearAvgSum[i] += row[i];
        }
        linearAvgCount++;
    }

    /** Latest committed row, or an all-zero row if nothing's arrived yet. */
    double[] latestRow() {
        return filledRows == 0 ? new double[Math.max(bins, 1)] : rowAt(filledRows - 1);
    }

    double[] cumulativeRow() {
        return cumulativeMax == null ? latestRow() : cumulativeMax;
    }

    double[] linearAvgRow() {
        if (linearAvgSum == null || linearAvgCount == 0) {
            return latestRow();
        }
        double[] avg = new double[bins];
        for (int i = 0; i < bins; i++) {
            avg[i] = linearAvgSum[i] / linearAvgCount;
        }
        return avg;
    }

    /** cbRef: freezes the currently-displayed data as a static snapshot until cleared/re-captured. */
    void captureReference() {
        referenceSnapshot = latestRow().clone();
    }

    double[] referenceRow() {
        return referenceSnapshot == null ? latestRow() : referenceSnapshot;
    }

    /** pbClear ("X" over the plot) and cbClear's "clear on band change": resets history and every accumulator. */
    void clearHistory() {
        nextRow = 0;
        filledRows = 0;
        cumulativeMax = null;
        linearAvgSum = null;
        linearAvgCount = 0;
        referenceSnapshot = null;
        for (Listener l : listeners) {
            l.onCleared();
        }
    }
}
