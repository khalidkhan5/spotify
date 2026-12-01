package com.spotifyclone.web.dto;

import com.spotifyclone.domain.Role;
import com.spotifyclone.domain.SubscriptionType;
import com.spotifyclone.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class UserDtos {

    private UserDtos() {}

    /** What the API shows about a user. Never includes the password hash. */
    public record UserResponse(
            Long id,
            String email,
            String displayName,
            Role role,
            SubscriptionType subscriptionType,
            String country,
            @Schema(description = "Set only for ARTIST accounts") Long artistId,
            Instant createdAt,
            Instant lastLogin
    ) {
        public static UserResponse of(User user, Long artistId) {
            return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole(),
                    user.getSubscriptionType(), user.getCountry(), artistId, user.getCreatedAt(), user.getLastLogin());
        }
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 100) @Schema(example = "Khalid K") String displayName,
            @Pattern(regexp = "^[A-Z]{2}$", message = "must be a 2-letter country code like IN")
            @Schema(example = "IN") String country
    ) {}
}
