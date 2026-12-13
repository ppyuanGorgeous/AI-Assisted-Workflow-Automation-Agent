package com.deepak.prreview.common;

import java.util.List;

public record ReviewOutput(List<ReviewFinding> findings) {

    public ReviewOutput {
        findings = List.copyOf(findings);
    }
}
