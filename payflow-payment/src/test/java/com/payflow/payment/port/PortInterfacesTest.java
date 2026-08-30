package com.payflow.payment.port;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.SagaStep;
import com.payflow.payment.domain.StepStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PortInterfacesTest {

    @Test
    @DisplayName("PaymentRepository interface has expected methods with CAS and OCC signatures")
    void testPaymentRepositoryInterfaceSignatures() throws NoSuchMethodException {
        Class<PaymentRepository> clazz = PaymentRepository.class;
        assertTrue(clazz.isInterface(), "PaymentRepository must be an interface");

        Method saveMethod = clazz.getMethod("save", Payment.class);
        assertEquals(Payment.class, saveMethod.getReturnType());

        Method findById = clazz.getMethod("findById", UUID.class);
        assertEquals(Optional.class, findById.getReturnType());

        Method findByIdempotencyKey = clazz.getMethod("findByIdempotencyKey", String.class);
        assertEquals(Optional.class, findByIdempotencyKey.getReturnType());

        // CAS updateStatus taking fromStatus, toStatus, and version
        Method updateStatus = clazz.getMethod("updateStatus", UUID.class, PaymentStatus.class, PaymentStatus.class, int.class);
        assertEquals(int.class, updateStatus.getReturnType());

        Method setError = clazz.getMethod("setError", UUID.class, String.class);
        assertEquals(void.class, setError.getReturnType());
    }

    @Test
    @DisplayName("SagaStepRepository interface has step tracking methods")
    void testSagaStepRepositoryInterfaceSignatures() throws NoSuchMethodException {
        Class<SagaStepRepository> clazz = SagaStepRepository.class;
        assertTrue(clazz.isInterface(), "SagaStepRepository must be an interface");

        Method createSteps = clazz.getMethod("createSteps", UUID.class, List.class);
        assertEquals(void.class, createSteps.getReturnType());

        Method updateStepStatus = clazz.getMethod("updateStepStatus", long.class, StepStatus.class);
        assertEquals(void.class, updateStepStatus.getReturnType());

        Method findByPaymentId = clazz.getMethod("findByPaymentId", UUID.class);
        assertEquals(List.class, findByPaymentId.getReturnType());
    }

    @Test
    @DisplayName("AccountServicePort interface has forward and compensation methods")
    void testAccountServicePortInterfaceSignatures() throws NoSuchMethodException {
        Class<AccountServicePort> clazz = AccountServicePort.class;
        assertTrue(clazz.isInterface(), "AccountServicePort must be an interface");

        // Forward operations
        Method holdFunds = clazz.getMethod("holdFunds", UUID.class, UUID.class, long.class, String.class);
        assertNotNull(holdFunds);

        Method debitAccount = clazz.getMethod("debitAccount", UUID.class, UUID.class, long.class, String.class);
        assertNotNull(debitAccount);

        // Compensation operations
        Method releaseFunds = clazz.getMethod("releaseFunds", UUID.class, UUID.class);
        assertNotNull(releaseFunds);

        Method reverseDebit = clazz.getMethod("reverseDebit", UUID.class, UUID.class);
        assertNotNull(reverseDebit);
    }

    @Test
    @DisplayName("LedgerServicePort interface has post and reverse methods taking idempotencyKey")
    void testLedgerServicePortInterfaceSignatures() throws NoSuchMethodException {
        Class<LedgerServicePort> clazz = LedgerServicePort.class;
        assertTrue(clazz.isInterface(), "LedgerServicePort must be an interface");

        Method postTransaction = clazz.getMethod("postTransaction", UUID.class, UUID.class, UUID.class, long.class, String.class, String.class);
        assertNotNull(postTransaction);

        Method reverseTransaction = clazz.getMethod("reverseTransaction", UUID.class, String.class);
        assertNotNull(reverseTransaction);
    }
}
