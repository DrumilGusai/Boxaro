package com.boxaro.returns;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchase-returns")
@RequiredArgsConstructor
public class PurchaseReturnController {

    private final PurchaseReturnService service;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<ReturnDtos.PurchaseReturnSummaryDto> list(
            @RequestParam(required = false) PurchaseReturnStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF','PURCHASE_OFFICER','SALES_OFFICER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public ReturnDtos.PurchaseReturnDto get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReturnDtos.PurchaseReturnDto create(@Valid @RequestBody ReturnDtos.PurchaseReturnRequest req) {
        return service.create(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping("/{id}/submit")
    public ReturnDtos.PurchaseReturnDto submit(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.submit(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/approve")
    public ReturnDtos.PurchaseReturnDto approve(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.approve(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/reject")
    public ReturnDtos.PurchaseReturnDto reject(
            @PathVariable UUID id,
            @Valid @RequestBody ReturnDtos.RejectRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.reject(id, actor.getId(), req.reason());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','PURCHASE_OFFICER')")
    @PostMapping("/{id}/cancel")
    public ReturnDtos.PurchaseReturnDto cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','WAREHOUSE_STAFF')")
    @PostMapping("/{id}/dispatch")
    public ReturnDtos.PurchaseReturnDto dispatch(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.dispatch(id, actor.getId());
    }
}
