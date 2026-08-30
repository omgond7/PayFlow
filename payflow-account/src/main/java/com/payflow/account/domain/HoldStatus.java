package com.payflow.account.domain;

/**
 * Lifecycle status of a fund hold/reservation.
 */
public enum HoldStatus {
    ACTIVE,
    CAPTURED,
    RELEASED,
    EXPIRED
}
