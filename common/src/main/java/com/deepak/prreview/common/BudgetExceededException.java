package com.deepak.prreview.common;

public final class BudgetExceededException extends AgentException {

    private static final long serialVersionUID = 1L;

    public BudgetExceededException(String message) {
        super(message);
    }
}
