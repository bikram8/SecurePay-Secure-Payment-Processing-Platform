package com.securepay.domain.enums;

/** Payment rail. Each carries a different inherent risk weighting. */
public enum Channel {
    UPI(0.35),
    IMPS(0.55),
    NEFT(0.25),
    RTGS(0.20),
    CARD(0.65),
    WALLET(0.45);

    private final double inherentRisk;

    Channel(double inherentRisk) {
        this.inherentRisk = inherentRisk;
    }

    public double getInherentRisk() {
        return inherentRisk;
    }
}
