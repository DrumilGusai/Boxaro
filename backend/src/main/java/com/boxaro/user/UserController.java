package com.boxaro.user;

import com.boxaro.auth.AuthDtos;
import com.boxaro.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @GetMapping
    public Page<UserDtos.UserSummaryDto> list(@PageableDefault(size = 20) Pageable pageable) {
        return userService.listTenantUsers(cap(pageable));
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/invite")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDtos.InviteResponse invite(
            @Valid @RequestBody UserDtos.InviteUserRequest req,
            @AuthenticationPrincipal UserPrincipal actor) {
        return userService.invite(req, actor);
    }

    @PostMapping("/invites/accept")
    public AuthDtos.AuthResponse acceptInvite(@Valid @RequestBody UserDtos.AcceptInviteRequest req) {
        return userService.acceptInvite(req);
    }

    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @PostMapping("/{id}/disable")
    public UserDtos.UserSummaryDto disable(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        return userService.disable(id, actor);
    }

    private Pageable cap(Pageable p) {
        return p.getPageSize() > 100 ? PageRequest.of(p.getPageNumber(), 100, p.getSort()) : p;
    }
}
