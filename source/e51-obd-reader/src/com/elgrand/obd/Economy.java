package com.elgrand.obd;

/**
 * Fuel economy worked out from air flow (MAF g/s) and speed, assuming petrol at 14.7:1 and 745 g/litre.
 * Estimate (±10 % or so): the ECU doesn't report fuel used directly.
 */
final class Economy {
    private static final double AFR = 14.7, G_PER_L = 745, L_PER_GAL = 4.54609, MI_PER_KM = 0.621371;
    private float kmh;
    volatile float mpgNow = -1;     // -1 = standing still
    volatile float litresPerHour;

    synchronized void reset() { kmh = 0; mpgNow = -1; litresPerHour = 0; }

    synchronized void speed(float k) { kmh = k; }

    synchronized void maf(float gps, long t) {
        double lph = gps / AFR / G_PER_L * 3600.0;
        litresPerHour = (float) lph;
        mpgNow = kmh < 5 || lph <= 0 ? -1 : (float) ((kmh * MI_PER_KM) / (lph / L_PER_GAL));
    }
}
