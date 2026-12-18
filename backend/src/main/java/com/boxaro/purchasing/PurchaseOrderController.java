package com.boxaro.purchasing;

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
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService service;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<PurchaseOrderDtos.PurchaseOrderSummaryDto> list(
            @RequestParam(required = false) PurchaseOrderStatus status,
            @RequestParam(required = false) UUID supplierId,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, supplierId, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public PurchaseOrderDtos.PurchaseOrderDto get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderDtos.PurchaseOrderDto create(@Valid @RequestBody PurchaseOrderDtos.PurchaseOrderRequest req) {
        return service.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PutMapping("/{id}")
    public PurchaseOrderDtos.PurchaseOrderDto update(
            @PathVariable UUID id,
            @Valid @RequestBody PurchaseOrderDtos.PurchaseOrderRequest req) {
        return service.update(id, req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping("/{id}/submit")
    public PurchaseOrderDtos.PurchaseOrderDto submit(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.submit(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/approve")
    public PurchaseOrderDtos.PurchaseOrderDto approve(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.approve(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/reject")
    public PurchaseOrderDtos.PurchaseOrderDto reject(
            @PathVariable UUID id,
            @Valid @RequestBody PurchaseOrderDtos.RejectRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.reject(id, actor.getId(), req.reason());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping("/{id}/cancel")
    public PurchaseOrderDtos.PurchaseOrderDto cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF')")
    @PostMapping("/{id}/receive")
    public PurchaseOrderDtos.PurchaseOrderDto receive(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.receive(id, actor.getId());
    }
}
