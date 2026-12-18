package com.boxaro.notification;

import com.boxaro.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService service;

    @GetMapping
    public NotificationDtos.NotificationInboxDto inbox(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "30") int limit) {
        return service.inbox(actor.getId(), limit);
    }

    @PostMapping("/{id}/read")
    public NotificationDtos.NotificationDto markRead(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return service.markRead(id, actor.getId());
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead(@AuthenticationPrincipal UserPrincipal actor) {
        service.markAllRead(actor.getId());
    }
}
