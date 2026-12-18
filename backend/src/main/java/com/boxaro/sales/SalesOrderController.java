package com.boxaro.sales;

import com.boxaro.common.PaginationUtil;
import com.boxaro.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sales-orders")
@RequiredArgsConstructor
public class SalesOrderController {

    private final SalesOrderService service;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<SalesOrderDtos.SalesOrderSummaryDto> list(
            @RequestParam(required = false) SalesOrderStatus status,
            @RequestParam(required = false) UUID customerId,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, customerId, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public SalesOrderDtos.SalesOrderDto get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SalesOrderDtos.SalesOrderDto create(@Valid @RequestBody SalesOrderDtos.SalesOrderRequest req) {
        return service.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @PutMapping("/{id}")
    public SalesOrderDtos.SalesOrderDto update(
            @PathVariable UUID id,
            @Valid @RequestBody SalesOrderDtos.SalesOrderRequest req) {
        return service.update(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @PostMapping("/{id}/submit")
    public SalesOrderDtos.SalesOrderDto submit(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.submit(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/approve")
    public SalesOrderDtos.SalesOrderDto approve(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.approve(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/reject")
    public SalesOrderDtos.SalesOrderDto reject(
            @PathVariable UUID id,
            @Valid @RequestBody SalesOrderDtos.RejectRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.reject(id, actor.getId(), req.reason());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','SALES_OFFICER')")
    @PostMapping("/{id}/cancel")
    public SalesOrderDtos.SalesOrderDto cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF')")
    @PostMapping("/{id}/ship")
    public SalesOrderDtos.SalesOrderDto ship(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.ship(id, actor.getId());
    }
}
