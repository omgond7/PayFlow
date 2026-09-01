package com.payflow.gateway.controller;

import com.payflow.common.kafka.DlqMessage;
import com.payflow.common.kafka.DlqService;
import com.payflow.gateway.dto.DlqMessageResponseDto;
import com.payflow.gateway.dto.DlqReprocessResponseDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Admin REST endpoints for inspecting Dead Letter Queue poison-pill messages
 * and triggering operational replay / reprocessing into Apache Kafka.
 */
@RestController
@RequestMapping("/admin/dlq")
public class AdminDlqController {

    private static final Logger log = LoggerFactory.getLogger(AdminDlqController.class);

    private final DlqService dlqService;

    @Autowired
    public AdminDlqController(@Autowired(required = false) DlqService dlqService) {
        this.dlqService = dlqService;
    }

    /**
     * Lists dead letter queue messages.
     *
     * @param limit           maximum number of entries to return (default: 100)
     * @param unprocessedOnly whether to filter only unprocessed items (default: true)
     */
    @GetMapping
    public ResponseEntity<List<DlqMessageResponseDto>> listDlqMessages(
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "true") boolean unprocessedOnly) {
        if (dlqService == null) {
            return ResponseEntity.ok(Collections.emptyList());
        }

        List<DlqMessage> messages = unprocessedOnly
                ? dlqService.listUnprocessed(limit)
                : dlqService.listAll(limit);

        List<DlqMessageResponseDto> dtos = messages.stream()
                .map(DlqMessageResponseDto::from)
                .toList();

        return ResponseEntity.ok(dtos);
    }

    /**
     * Reprocesses a specific dead letter queue entry by ID.
     *
     * @param id the DLQ entry primary key
     */
    @PostMapping("/{id}/reprocess")
    public ResponseEntity<DlqReprocessResponseDto> reprocessMessage(@PathVariable("id") Long id) {
        log.info("Admin request to reprocess DLQ message: id={}", id);
        if (dlqService == null) {
            return ResponseEntity.status(500).body(new DlqReprocessResponseDto(id, "FAILED", "DlqService not available", null));
        }

        dlqService.reprocessMessage(id);
        return ResponseEntity.ok(DlqReprocessResponseDto.success(id));
    }

    /**
     * Returns the count of currently unprocessed dead letter queue entries.
     */
    @GetMapping("/count")
    public ResponseEntity<Map<String, Long>> getUnprocessedCount() {
        long count = dlqService != null ? dlqService.countUnprocessed() : 0L;
        return ResponseEntity.ok(Map.of("unprocessedCount", count));
    }
}
