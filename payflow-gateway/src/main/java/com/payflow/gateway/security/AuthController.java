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

    public record TokenRequest(String clientId, String clientSecret, String username, String role) {
        public TokenRequest(String username, String role) {
            this(null, null, username, role);
        }
    }
    public record TokenResponse(String token, String tokenType, String username, String role, long expiresIn) {}

    /**
     * Issues a signed JWT Bearer token for client requests.
     */
    @PostMapping("/token")
    public ResponseEntity<TokenResponse> generateToken(@RequestBody(required = false) TokenRequest request) {
        String username = "payflow-client";
        String role = "ROLE_USER";

        if (request != null) {
            if (request.clientId() != null && !request.clientId().isBlank()) {
                username = request.clientId().trim();
            } else if (request.username() != null && !request.username().isBlank()) {
                username = request.username().trim();
            }

            if (request.role() != null && !request.role().isBlank()) {
                try {
                    role = JwtTokenProvider.normalizeAndValidateRole(request.role());
                } catch (IllegalArgumentException e) {
                    return ResponseEntity.badRequest().build();
                }
            }
        }

        String token = tokenProvider.generateToken(username, role);
        return ResponseEntity.ok(new TokenResponse(token, "Bearer", username, role, tokenProvider.getTokenValiditySeconds()));
    }
}

