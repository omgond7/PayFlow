package com.payflow.gateway.security;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller exposing authentication and JWT token issuance endpoints.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final JwtTokenProvider tokenProvider;

    public AuthController(JwtTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    public record TokenRequest(String username, String role) {}
    public record TokenResponse(String token, String tokenType, String username, String role) {}

    /**
     * Issues a signed JWT Bearer token for client requests.
     */
    @PostMapping("/token")
    public ResponseEntity<TokenResponse> generateToken(@RequestBody(required = false) TokenRequest request) {
        String username = (request != null && request.username() != null && !request.username().isBlank())
                ? request.username()
                : "payflow-client";
        String role = (request != null && request.role() != null && !request.role().isBlank())
                ? request.role()
                : "ROLE_USER";

        String token = tokenProvider.generateToken(username, role);
        return ResponseEntity.ok(new TokenResponse(token, "Bearer", username, role));
    }
}
