package com.payflow.gateway.client;

import com.payflow.ledger.v1.GetBalanceAtTimeRequest;
import com.payflow.ledger.v1.GetBalanceAtTimeResponse;
import com.payflow.ledger.v1.GetEntriesRequest;
import com.payflow.ledger.v1.GetEntriesResponse;
import com.payflow.ledger.v1.LedgerServiceGrpc;
import net.devh.boot.grpc.client.inject.GrpcClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Outbound gRPC client connecting API Gateway to Ledger Service.
 */
@Service
public class LedgerGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(LedgerGrpcClient.class);
    private static final long GRPC_DEADLINE_SECONDS = 30L;

    @GrpcClient("ledger-service")
    private LedgerServiceGrpc.LedgerServiceBlockingStub ledgerStub;

    public LedgerGrpcClient() {
    }

    public LedgerGrpcClient(LedgerServiceGrpc.LedgerServiceBlockingStub ledgerStub) {
        this.ledgerStub = ledgerStub;
    }

    /**
     * Proxies chronological ledger entries retrieval request to Ledger gRPC Service.
     */
    public GetEntriesResponse getEntries(UUID accountId, int limit) {
        log.info("Gateway proxying GetEntries for accountId: {}, limit: {}", accountId, limit);

        GetEntriesRequest request = GetEntriesRequest.newBuilder()
                .setAccountId(accountId != null ? accountId.toString() : "")
                .setLimit(limit > 0 ? limit : 50)
                .build();

        return ledgerStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
                .getEntries(request);
    }

    /**
     * Proxies point-in-time balance query to Ledger gRPC Service.
     */
    public GetBalanceAtTimeResponse getBalanceAtTime(UUID accountId, String atTimestamp) {
        log.info("Gateway proxying GetBalanceAtTime for accountId: {}, at: {}", accountId, atTimestamp);

        GetBalanceAtTimeRequest.Builder builder = GetBalanceAtTimeRequest.newBuilder()
                .setAccountId(accountId != null ? accountId.toString() : "");

        if (atTimestamp != null && !atTimestamp.trim().isEmpty()) {
            builder.setAt(atTimestamp.trim());
        }

        return ledgerStub.withDeadlineAfter(GRPC_DEADLINE_SECONDS, TimeUnit.SECONDS)
                .getBalanceAtTime(builder.build());
    }
}
