package com.payflow.account.port;

import com.payflow.account.domain.PaymentCredit;

import java.util.Optional;
import java.util.UUID;

/**
 * Port for the per-payment credit records that make destination credits idempotent.
 */
public interface PaymentCreditRepository {

    PaymentCredit save(PaymentCredit credit);

    Optional<PaymentCredit> findByPaymentId(UUID paymentId);
}
