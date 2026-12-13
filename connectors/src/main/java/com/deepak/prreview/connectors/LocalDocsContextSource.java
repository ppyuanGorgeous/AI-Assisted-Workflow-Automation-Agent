package com.deepak.prreview.connectors;

import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import java.util.List;

public final class LocalDocsContextSource implements ContextSource {

    private final ContextSource delegate;
    private final String reviewPolicy;

    public LocalDocsContextSource(ContextSource delegate, String reviewPolicy) {
        this.delegate = delegate;
        this.reviewPolicy = reviewPolicy;
    }

    public String reviewPolicy() {
        return reviewPolicy;
    }

    @Override
    public PullRequestMetadata fetchMetadata(PullRequestRef reference) {
        return delegate.fetchMetadata(reference);
    }

    @Override
    public List<ChangedFile> listChangedFiles(PullRequestRef reference) {
        return delegate.listChangedFiles(reference);
    }

    @Override
    public String fetchDiff(PullRequestRef reference) {
        return delegate.fetchDiff(reference);
    }

    @Override
    public String fetchFileContents(PullRequestRef reference, String path, String ref) {
        return delegate.fetchFileContents(reference, path, ref);
    }

    @Override
    public List<String> searchRepository(PullRequestRef reference, String query) {
        return delegate.searchRepository(reference, query);
    }

    @Override
    public void postReviewComment(PullRequestRef reference, String headSha, String body) {
        delegate.postReviewComment(reference, headSha, body);
    }
}
