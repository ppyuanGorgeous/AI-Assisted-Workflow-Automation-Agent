package com.deepak.prreview.connectors;

import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import java.util.List;

public interface ContextSource {

    PullRequestMetadata fetchMetadata(PullRequestRef reference);

    List<ChangedFile> listChangedFiles(PullRequestRef reference);

    String fetchDiff(PullRequestRef reference);

    String fetchFileContents(PullRequestRef reference, String path, String ref);

    List<String> searchRepository(PullRequestRef reference, String query);

    void postReviewComment(PullRequestRef reference, String headSha, String body);
}
