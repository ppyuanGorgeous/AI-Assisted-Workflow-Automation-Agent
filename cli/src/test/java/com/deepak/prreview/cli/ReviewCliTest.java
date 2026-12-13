package com.deepak.prreview.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ReviewCliTest {

    @Test
    void parsesGitHubPullRequestUrl() {
        com.deepak.prreview.common.PullRequestRef reference =
                ReviewCli.parsePullRequestUrl("https://github.com/acme/payments/pull/17");

        assertThat(reference.owner()).isEqualTo("acme");
        assertThat(reference.repository()).isEqualTo("payments");
        assertThat(reference.pullRequestNumber()).isEqualTo(17);
    }

    @Test
    void rejectsNonPullRequestUrl() {
        assertThatThrownBy(() -> ReviewCli.parsePullRequestUrl("https://github.com/acme/payments"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
