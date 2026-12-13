package com.deepak.prreview.common;

public final class DependencyUnavailableException extends AgentException {

    private static final long serialVersionUID = 1L;

    public DependencyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
