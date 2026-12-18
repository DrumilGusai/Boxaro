package com.boxaro.common;

import lombok.Getter;

@Getter
public class IllegalStateTransitionException extends RuntimeException {

    private final String currentStatus;

    public IllegalStateTransitionException(String currentStatus, String message) {
        super(message);
        this.currentStatus = currentStatus;
    }
}
