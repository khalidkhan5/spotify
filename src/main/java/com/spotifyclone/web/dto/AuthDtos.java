package com.spotifyclone.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request/response bodies for /auth/*. Records = immutable DTOs with no boilerplate. */
public final class AuthDtos {

    private AuthDtos() {}

    /** Roles you may pick when signing up. ADMIN is never self-assigned. */
    public enum SignupRole { USER, ARTIST }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255)
            @Schema(example = "listener@example.com") String email,

            @NotBlank @Size(min = 8, max = 72)   // BCrypt only uses the first 72 bytes
            @Schema(example = "password123") String password,

            @NotBlank @Size(max = 100)
            @Schema(example = "Khalid") String displayName,

            @NotNull
            @Schema(description = "ARTIST accounts also get an artist profile (needed to upload songs)",
                    example = "USER") SignupRole role,

            @Pattern(regexp = "^[A-Z]{2}$", message = "must be a 2-letter country code like IN")
            @Schema(example = "IN") String country
    ) {}

    public record LoginRequest(
            @NotBlank @Email @Schema(example = "listener@example.com") String email,
            @NotBlank @Schema(example = "password123") String password
    ) {}

    public record TokenResponse(
            @Schema(description = "Paste this into Swagger's Authorize button") String accessToken,
            String tokenType,
            long expiresInSeconds
    ) {}
}
