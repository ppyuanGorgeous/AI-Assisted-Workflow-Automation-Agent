package com.deepak.prreview.worker;

import com.deepak.prreview.agent.AgentRunResult;
import com.deepak.prreview.agent.AgentRuntime;
import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import com.deepak.prreview.common.ReviewContext;
import com.deepak.prreview.connectors.ContextSource;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;

public final class ReviewJobProcessor {

    private final ContextSource contextSource;
    private final AgentRuntime agentRuntime;
    private final ReviewResultRepository resultRepository;
    private final ReviewActionService actionService;
    private final Counter startedCounter;
    private final Counter completedCounter;
    private final Timer reviewTimer;
    private final String reviewInstructions;

    public ReviewJobProcessor(
            ContextSource contextSource,
            AgentRuntime agentRuntime,
            ReviewResultRepository resultRepository,
            ReviewActionService actionService,
            MeterRegistry meterRegistry,
            String reviewInstructions) {
        this.contextSource = contextSource;
        this.agentRuntime = agentRuntime;
        this.resultRepository = resultRepository;
        this.actionService = actionService;
        this.startedCounter = meterRegistry.counter("reviews_started_total");
        this.completedCounter = meterRegistry.counter("reviews_completed_total");
        this.reviewTimer = meterRegistry.timer("review_duration_seconds");
        this.reviewInstructions = reviewInstructions;
    }

    public void process(ReviewJob job) {
        startedCounter.increment();
        Timer.Sample timerSample = Timer.start();
        try {
            PullRequestRef reference = parseReference(job);
            PullRequestMetadata metadata = contextSource.fetchMetadata(reference);
            List<ChangedFile> changedFiles = contextSource.listChangedFiles(reference);
            ReviewContext reviewContext = new ReviewContext(
                    job.id(),
                    metadata,
                    changedFiles,
                    job.dryRun(),
                    job.correlationId());
            AgentRunResult result = agentRuntime.run(reviewInstructions, reviewContext);
            resultRepository.saveFindings(job.id(), result.output());
            actionService.publish(reviewContext, result.output());
            completedCounter.increment();
        } finally {
            timerSample.stop(reviewTimer);
        }
    }

    private PullRequestRef parseReference(ReviewJob job) {
        String[] repositoryParts = job.repository().split("/", 2);
        if (repositoryParts.length != 2) {
            throw new IllegalArgumentException("Invalid repository key: " + job.repository());
        }
        return new PullRequestRef(repositoryParts[0], repositoryParts[1], job.pullRequestNumber());
    }
}
