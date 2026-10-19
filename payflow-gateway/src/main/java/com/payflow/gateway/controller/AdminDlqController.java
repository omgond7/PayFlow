package com.payflow.gateway.controller;

import com.payflow.common.kafka.DlqMessage;
import com.payflow.common.kafka.DlqService;
import com.payflow.gateway.dto.DlqMessageResponseDto;
import com.payflow.gateway.dto.DlqReprocessResponseDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Admin REST endpoints for inspecting Dead Letter Queue poison-pill messages
 * and triggering operational replay / reprocessing into Apache Kafka.
 * Protected by Spring Security requiring ROLE_ADMIN authority.
 */
@RestController
@RequestMapping("/admin/dlq")
@PreAuthorize("hasRole('ADMIN')")
public class AdminDlqController {

    private static final Logger log = LoggerFactory.getLogger(AdminDlqController.class);

    private final DlqService dlqService;

    public AdminDlqController(DlqService dlqService) {
        this.dlqService = Objects.requireNonNull(dlqService, "dlqService must not be null");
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
    public ResponseEntity<DlqReprocessResponseDto> reprocessMessage(
            @PathVariable("id") Long id,
            Principal principal) {
        String actor = (principal != null && principal.getName() != null) ? principal.getName() : "admin";
        log.info("Admin request to reprocess DLQ message: id={}, actor={}", id, actor);
        dlqService.reprocessMessage(id, actor);
        return ResponseEntity.ok(DlqReprocessResponseDto.success(id));
    }

    /**
     * Returns the count of currently unprocessed dead letter queue entries.
     */
    @GetMapping("/count")
    public ResponseEntity<Map<String, Long>> getUnprocessedCount() {
        long count = dlqService.countUnprocessed();
        return ResponseEntity.ok(Map.of("unprocessedCount", count));
    }
}
