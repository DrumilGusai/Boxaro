package com.boxaro.warehouse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class WarehouseDtos {

    private WarehouseDtos() {
    }

    public record WarehouseRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String address,
            Boolean isActive
    ) {
    }

    public record WarehouseDto(
            UUID id,
            String code,
            String name,
            String address,
            boolean isActive,
            Instant createdAt
    ) {
    }
}
