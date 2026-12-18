package com.boxaro.tenant;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tenant/settings")
@RequiredArgsConstructor
public class TenantController {

    private final TenantService tenantService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @GetMapping
    public TenantDtos.TenantSettingsDto getSettings() {
        return tenantService.getSettings();
    }

    @PreAuthorize("hasRole('OWNER')")
    @PutMapping
    public TenantDtos.TenantSettingsDto updateSettings(
            @Valid @RequestBody TenantDtos.UpdateTenantSettingsRequest request) {
        return tenantService.updateSettings(request);
    }
}
