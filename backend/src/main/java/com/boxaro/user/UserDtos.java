package com.boxaro.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserSummaryDto(
            UUID id,
            String email,
            String fullName,
            Role role,
            UserStatus status,
            Instant lastLoginAt,
            Instant createdAt
    ) {
    }

    public record InviteUserRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 200) String fullName,
            @NotNull Role role
    ) {
    }

    public record InviteResponse(
            UUID inviteId,
            UUID userId,
            String email,
            Role role,
            Instant expiresAt,
            String inviteToken
    ) {
    }

    public record AcceptInviteRequest(
            @NotBlank String token,
            @NotBlank @Size(max = 200) String fullName,
            @NotBlank @Size(min = 8, max = 100) String password
    ) {
    }
}
