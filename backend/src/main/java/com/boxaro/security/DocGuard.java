package com.boxaro.security;

import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Security helper referenced by @PreAuthorize expressions to enforce
 * segregation of duties (e.g. creator cannot approve their own document).
 */
@Component("docGuard")
public class DocGuard {

    public boolean notSameUser(UUID creatorId, UUID currentUserId) {
        return creatorId == null || !creatorId.equals(currentUserId);
    }
}
