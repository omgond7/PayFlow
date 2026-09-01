package com.payflow.payment.adapter.in.grpc;

import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.usecase.PaymentService;
import com.payflow.payment.v1.CreatePaymentRequest;
import com.payflow.payment.v1.GetPaymentRequest;
import com.payflow.payment.v1.PaymentResponse;
import com.payflow.payment.v1.PaymentServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class PaymentGrpcServiceIT {

    @Mock
    private PaymentService paymentService;

    private Server inProcessServer;
    private ManagedChannel inProcessChannel;
    private PaymentServiceGrpc.PaymentServiceBlockingStub blockingStub;

    private UUID sourceAccountId;
    private UUID destAccountId;
    private UUID paymentId;

    @BeforeEach
    void setUp() throws IOException {
        String serverName = InProcessServerBuilder.generateName();
        PaymentGrpcService grpcService = new PaymentGrpcService(paymentService);

        inProcessServer = InProcessServerBuilder.forName(serverName)
                .directExecutor()
                .addService(grpcService)
                .build()
                .start();

        inProcessChannel = InProcessChannelBuilder.forName(serverName)
                .directExecutor()
                .build();

        blockingStub = PaymentServiceGrpc.newBlockingStub(inProcessChannel);

        sourceAccountId = UUID.randomUUID();
        destAccountId = UUID.randomUUID();
        paymentId = UUID.randomUUID();
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (inProcessChannel != null) {
            inProcessChannel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
        if (inProcessServer != null) {
            inProcessServer.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("gRPC RPC CreatePayment: verifies client-to-server serialization and response")
    void testGrpcCreatePayment() {
        Payment payment = new Payment(paymentId, "idem-it-key", sourceAccountId, destAccountId, 7500L, "INR", "IT test");
        when(paymentService.createPayment(
                eq("idem-it-key"),
                eq(sourceAccountId),
                eq(destAccountId),
                eq(7500L),
                eq("INR"),
                eq("IT test"),
                eq("")
        )).thenReturn(payment);

        CreatePaymentRequest request = CreatePaymentRequest.newBuilder()
                .setIdempotencyKey("idem-it-key")
                .setSourceAccountId(sourceAccountId.toString())
                .setDestAccountId(destAccountId.toString())
                .setAmount(7500L)
                .setCurrency("INR")
                .setDescription("IT test")
                .build();

        PaymentResponse response = blockingStub.createPayment(request);

        assertNotNull(response);
        assertEquals(paymentId.toString(), response.getPaymentId());
        assertEquals("idem-it-key", response.getIdempotencyKey());
        assertEquals(7500L, response.getAmount());
        assertEquals(com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_CREATED, response.getStatus());
    }

    @Test
    @DisplayName("gRPC RPC GetPayment: verifies payment lookup")
    void testGrpcGetPayment() {
        Payment payment = new Payment(paymentId, "idem-it-key", sourceAccountId, destAccountId, 7500L, "INR", "IT test");
        payment.setStatus(PaymentStatus.COMPLETED);
        when(paymentService.getPayment(paymentId)).thenReturn(payment);

        GetPaymentRequest request = GetPaymentRequest.newBuilder()
                .setPaymentId(paymentId.toString())
                .build();

        PaymentResponse response = blockingStub.getPayment(request);

        assertNotNull(response);
        assertEquals(paymentId.toString(), response.getPaymentId());
        assertEquals(com.payflow.payment.v1.PaymentStatus.PAYMENT_STATUS_COMPLETED, response.getStatus());
    }
}
