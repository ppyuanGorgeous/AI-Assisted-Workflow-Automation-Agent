package com.deepak.prreview.common;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record PullRequestRef(
        @NotBlank String owner,
        @NotBlank String repository,
        @Min(1) int pullRequestNumber) {

    public String repositoryKey() {
        return owner + "/" + repository;
    }
}
