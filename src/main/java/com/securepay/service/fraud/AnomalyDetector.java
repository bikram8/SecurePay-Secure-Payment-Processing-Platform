package com.securepay.service.fraud;

import org.springframework.stereotype.Component;

/**
 * Statistical anomaly component of the Fraud/Risk Engine.
 *
 * Deliberately not a machine-learning model: this is a deterministic,
 * explainable z-score style deviation measure over four behavioural
 * dimensions. Every point of the resulting score can be traced to a
 * specific input, which matters for regulatory defensibility.
 */
@Component
public class AnomalyDetector {

    /** Amount deviation beyond this multiple of the account average is maximal. */
    private static final double MAX_DEVIATION_RATIO = 10.0;
    private static final double MAX_GEO_KM = 2000.0;

    public double score(RiskContext ctx) {
        double amountDeviation = normaliseDeviation(ctx.getAmountDeviationRatio());
        double geoDeviation = Math.min(ctx.getGeoDistanceKm() / MAX_GEO_KM, 1.0);
        double deviceDeviation = (100.0 - clamp(ctx.getDeviceTrustScore(), 0, 100)) / 100.0;
        double timeDeviation = ctx.isNightTime() ? 1.0 : 0.0;

        double weighted =
                amountDeviation * 0.40
              + geoDeviation    * 0.25
              + deviceDeviation * 0.25
              + timeDeviation   * 0.10;

        return round(clamp(weighted * 100.0, 0, 100));
    }

    /**
     * Maps a deviation ratio onto 0-1. A ratio at or below 1 is entirely
     * normal; growth is logarithmic so a 20x spend is not scored twice as
     * anomalous as a 10x spend.
     */
    private double normaliseDeviation(double ratio) {
        if (ratio <= 1.0) return 0.0;
        double capped = Math.min(ratio, MAX_DEVIATION_RATIO);
        return Math.log(capped) / Math.log(MAX_DEVIATION_RATIO);
    }

    private double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
