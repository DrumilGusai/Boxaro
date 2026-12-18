package com.boxaro.alert;

import com.boxaro.common.PaginationUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/alerts")
@RequiredArgsConstructor
public class LowStockAlertController {

    private final LowStockAlertService service;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','PURCHASE_OFFICER','VIEWER')")
    @GetMapping
    public Page<AlertDtos.LowStockAlertDto> list(
            @RequestParam(required = false) AlertStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @PostMapping("/sweep")
    public Map<String, Integer> sweep() {
        return Map.of("evaluated", service.sweepCurrentTenant());
    }
}
