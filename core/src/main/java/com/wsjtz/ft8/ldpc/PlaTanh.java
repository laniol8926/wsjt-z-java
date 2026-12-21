package com.wsjtz.ft8.ldpc;

/**
 * Port of WSJT-Z's {@code lib/platanh.f90}: a fast piecewise-linear
 * approximation to -atanh, used in the LDPC belief-propagation check-node
 * update in place of a real {@code atanh} call.
 */
public final class PlaTanh {
    private PlaTanh() {}

    public static double compute(double x) {
        int sign = 1;
        double z = x;
        if (x < 0) {
            sign = -1;
            z = -x;
        }
        if (z <= 0.664) {
            return x / 0.83;
        } else if (z <= 0.9217) {
            return sign * (z - 0.4064) / 0.322;
        } else if (z <= 0.9951) {
            return sign * (z - 0.8378) / 0.0524;
        } else if (z <= 0.9998) {
            return sign * (z - 0.9914) / 0.0012;
        } else {
            return sign * 7.0;
        }
    }
}
