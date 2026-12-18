package com.boxaro.inventory;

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
@RequestMapping("/api/v1/stock-adjustments")
@RequiredArgsConstructor
public class StockAdjustmentController {

    private final StockAdjustmentService service;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','ACCOUNTANT','VIEWER')")
    @GetMapping
    public Page<TransferAdjustmentDtos.StockAdjustmentSummaryDto> list(
            @RequestParam(required = false) StockAdjustmentStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, PaginationUtil.cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER','ACCOUNTANT','VIEWER')")
    @GetMapping("/{id}")
    public TransferAdjustmentDtos.StockAdjustmentDto get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN','WAREHOUSE_MANAGER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransferAdjustmentDtos.StockAdjustmentDto create(
            @Valid @RequestBody TransferAdjustmentDtos.StockAdjustmentRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.create(req, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/approve")
    public TransferAdjustmentDtos.StockAdjustmentDto approve(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.approve(id, actor.getId());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/reject")
    public TransferAdjustmentDtos.StockAdjustmentDto reject(
            @PathVariable UUID id,
            @Valid @RequestBody TransferAdjustmentDtos.RejectRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.reject(id, actor.getId(), req.reason());
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/post")
    public TransferAdjustmentDtos.StockAdjustmentDto post(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.post(id, actor.getId());
    }
}
