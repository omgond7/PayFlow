package com.payflow.payment.adapter.in.grpc;

import com.payflow.common.error.PayFlowException;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.usecase.PaymentService;
import com.payflow.payment.v1.CreatePaymentRequest;
import com.payflow.payment.v1.GetPaymentRequest;
import com.payflow.payment.v1.PaymentResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class PaymentGrpcServiceTest {

    @Mock
    private PaymentService paymentService;

    @Mock
    private StreamObserver<PaymentResponse> responseObserver;

    private PaymentGrpcService grpcService;

    private UUID sourceAccountId;
    private UUID destAccountId;
    private UUID paymentId;

    @BeforeEach
    void setUp() {
        grpcService = new PaymentGrpcService(paymentService);
        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
        paymentId = UUID.randomUUID();
    }

    @Test
    @DisplayName("createPayment: successfully maps request, calls usecase, and returns PaymentResponse")
    void testCreatePayment_Success() {
        Payment payment = new Payment(paymentId, "idem-key-1", sourceAccountId, destAccountId, 5000L, "INR", "Test desc");
        when(paymentService.createPayment(
                eq("idem-key-1"),
                eq(sourceAccountId),
                eq(destAccountId),
                eq(5000L),
                eq("INR"),
                eq("Test desc"),
                eq("{\"tag\":\"test\"}")
        )).thenReturn(payment);

        CreatePaymentRequest request = CreatePaymentRequest.newBuilder()
                .setIdempotencyKey("idem-key-1")
                .setSourceAccountId(sourceAccountId.toString())
                .setDestAccountId(destAccountId.toString())
                .setAmount(5000L)
                .setCurrency("INR")
                .setDescription("Test desc")
                .setMetadata("{\"tag\":\"test\"}")
                .build();

        grpcService.createPayment(request, responseObserver);

        ArgumentCaptor<PaymentResponse> captor = ArgumentCaptor.forClass(PaymentResponse.class);
        verify(responseObserver).onNext(captor.capture());
        verify(responseObserver).onCompleted();

        PaymentResponse response = captor.getValue();
        assertEquals(paymentId.toString(), response.getPaymentId());
        assertEquals("idem-key-1", response.getIdempotencyKey());
        assertEquals(5000L, response.getAmount());
        assertEquals("INR", response.getCurrency());
        assertEquals(com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_CREATED, response.getStatus());
    }

    @Test
    @DisplayName("createPayment: invalid UUID maps to INVALID_ARGUMENT")
    void testCreatePayment_InvalidUuid() {
        CreatePaymentRequest request = CreatePaymentRequest.newBuilder()
                .setIdempotencyKey("idem-key-1")
                .setSourceAccountId("bad-uuid")
                .setDestAccountId(destAccountId.toString())
                .setAmount(5000L)
                .build();

        grpcService.createPayment(request, responseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(responseObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.INVALID_ARGUMENT, srvEx.getStatus().getCode());
    }

    @Test
    @DisplayName("getPayment: returns PaymentResponse for found payment")
    void testGetPayment_Success() {
        Payment payment = new Payment(paymentId, "idem-key-2", sourceAccountId, destAccountId, 10000L, "INR", "Found");
        payment.setStatus(PaymentStatus.COMPLETED);
        when(paymentService.getPayment(paymentId)).thenReturn(payment);

        GetPaymentRequest request = GetPaymentRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .build();

        grpcService.getPayment(request, responseObserver);

        ArgumentCaptor<PaymentResponse> captor = ArgumentCaptor.forClass(PaymentResponse.class);
        verify(responseObserver).onNext(captor.capture());
        verify(responseObserver).onCompleted();

        PaymentResponse response = captor.getValue();
        assertEquals(paymentId.toString(), response.getPaymentId());
        assertEquals(com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_COMPLETED, response.getStatus());
    }

    @Test
    @DisplayName("getPayment: missing payment maps to NOT_FOUND")
    void testGetPayment_NotFound() {
        when(paymentService.getPayment(paymentId)).thenThrow(PayFlowException.notFound("Payment not found"));

        GetPaymentRequest request = GetPaymentRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .build();

        grpcService.getPayment(request, responseObserver);

        ArgumentCaptor<Throwable> errorCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(responseObserver).onError(errorCaptor.capture());

        assertTrue(errorCaptor.getValue() instanceof StatusRuntimeException);
        StatusRuntimeException srvEx = (StatusRuntimeException) errorCaptor.getValue();
        assertEquals(Status.Code.NOT_FOUND, srvEx.getStatus().getCode());
    }
}
