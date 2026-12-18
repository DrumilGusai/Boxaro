package com.boxaro.partner;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class PartnerDtos {

    private PartnerDtos() {
    }

    public record SupplierRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 150) String contactName,
            @Email @Size(max = 255) String email,
            @Size(max = 30) String phone,
            @Size(max = 1000) String address,
            @Min(0) @Max(365) Integer paymentTermsDays,
            Boolean isActive
    ) {
    }

    public record SupplierDto(
            UUID id,
            String code,
            String name,
            String contactName,
            String email,
            String phone,
            String address,
            int paymentTermsDays,
            boolean isActive,
            Instant createdAt
    ) {
    }

    public record CustomerRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 150) String contactName,
            @Email @Size(max = 255) String email,
            @Size(max = 30) String phone,
            @Size(max = 1000) String billingAddress,
            @Size(max = 1000) String shippingAddress,
            @Min(0) @Max(365) Integer paymentTermsDays,
            Boolean isActive
    ) {
    }

    public record CustomerDto(
            UUID id,
            String code,
            String name,
            String contactName,
            String email,
            String phone,
            String billingAddress,
            String shippingAddress,
            int paymentTermsDays,
            boolean isActive,
            Instant createdAt
    ) {
    }
}
