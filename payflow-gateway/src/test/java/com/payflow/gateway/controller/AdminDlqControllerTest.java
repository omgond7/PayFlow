package com.payflow.gateway.controller;

import com.payflow.common.error.PayFlowException;
import com.payflow.common.kafka.DlqMessage;
import com.payflow.common.kafka.DlqService;
import com.payflow.gateway.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.payflow.gateway.error.GatewayExceptionHandler;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;

@WebMvcTest(AdminDlqController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GatewayExceptionHandler.class)
@WithMockUser(roles = "ADMIN")
public class AdminDlqControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DlqService dlqService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("GET /admin/dlq returns list of unprocessed messages")
    void testListDlqMessages() throws Exception {
        DlqMessage msg1 = new DlqMessage(
                1L,
                "payment.events",
                "pay-1",
                "{\"amount\":100}",
                "Network timeout",
                Instant.parse("2026-09-01T12:00:00Z"),
                null
        );

        when(dlqService.listUnprocessed(100)).thenReturn(List.of(msg1));

        mockMvc.perform(get("/admin/dlq")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].topic").value("payment.events"))
                .andExpect(jsonPath("$[0].msgKey").value("pay-1"))
                .andExpect(jsonPath("$[0].reprocessed").value(false));

        verify(dlqService).listUnprocessed(100);
    }

    @Test
    @DisplayName("POST /admin/dlq/{id}/reprocess succeeds with 200 OK")
    void testReprocessMessage_Success() throws Exception {
        when(dlqService.reprocessMessage(eq(42L), any())).thenReturn(true);

        mockMvc.perform(post("/admin/dlq/42/reprocess")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.status").value("REPROCESSED"));

        verify(dlqService).reprocessMessage(eq(42L), any());
    }

    @Test
    @DisplayName("POST /admin/dlq/{id}/reprocess returns 404 when message not found")
    void testReprocessMessage_NotFound() throws Exception {
        doThrow(PayFlowException.notFound("DLQ entry 999 not found"))
                .when(dlqService).reprocessMessage(eq(999L), any());

        mockMvc.perform(post("/admin/dlq/999/reprocess")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("POST /admin/dlq/{id}/reprocess returns 409 when message already reprocessed")
    void testReprocessMessage_Conflict() throws Exception {
        doThrow(PayFlowException.conflict("DLQ entry 5 already reprocessed"))
                .when(dlqService).reprocessMessage(eq(5L), any());

        mockMvc.perform(post("/admin/dlq/5/reprocess")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("GET /admin/dlq/count returns total pending count")
    void testGetUnprocessedCount() throws Exception {
        when(dlqService.countUnprocessed()).thenReturn(7L);

        mockMvc.perform(get("/admin/dlq/count")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unprocessedCount").value(7));

        verify(dlqService).countUnprocessed();
    }
}
