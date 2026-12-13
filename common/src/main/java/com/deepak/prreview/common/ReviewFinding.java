package com.deepak.prreview.common;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ReviewFinding(
        @NotNull ReviewDimension dimension,
        @NotNull FindingSeverity severity,
        @NotBlank String filePath,
        @Min(1) int line,
        @NotBlank String problem,
        @NotBlank String impact,
        @NotBlank String fix) {
}
