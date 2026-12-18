package com.boxaro.tenant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class TenantDtos {

    private TenantDtos() {
    }

    public record TenantSettingsDto(
            UUID id,
            String name,
            String slug,
            TenantStatus status,
            String currencyCode,
            boolean allowNegativeStock,
            int invoiceDueDays,
            String address,
            String taxRegistrationNo,
            boolean lowStockEmailEnabled,
            Instant createdAt
    ) {
    }

    public record UpdateTenantSettingsRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$", message = "Currency code must be 3 letters") String currencyCode,
            boolean allowNegativeStock,
            @Min(0) @Max(365) int invoiceDueDays,
            @Size(max = 1000) String address,
            @Size(max = 50) String taxRegistrationNo,
            boolean lowStockEmailEnabled
    ) {
    }
}
