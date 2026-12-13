package com.deepak.prreview.worker;

import com.deepak.prreview.common.BudgetExceededException;
import com.deepak.prreview.common.DependencyUnavailableException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

public final class ReviewWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReviewWorker.class);
    private static final Duration JOB_LEASE = Duration.ofMinutes(15);
    private static final Duration DEFER_DELAY = Duration.ofMinutes(2);
    private static final int MAX_JOB_ATTEMPTS = 5;

    private final ReviewJobRepository jobRepository;
    private final ReviewJobProcessor jobProcessor;
    private final Counter failedCounter;

    public ReviewWorker(
            ReviewJobRepository jobRepository,
            ReviewJobProcessor jobProcessor,
            MeterRegistry meterRegistry) {
        this.jobRepository = jobRepository;
        this.jobProcessor = jobProcessor;
        this.failedCounter = meterRegistry.counter("reviews_failed_total");
        meterRegistry.gauge("job_queue_depth", jobRepository, ReviewJobRepository::queueDepth);
    }

    @Scheduled(fixedDelayString = "${review.worker.poll-delay:1000}")
    public void poll() {
        Optional<ReviewJob> claimedJob = jobRepository.claimNext(JOB_LEASE);
        if (claimedJob.isEmpty()) {
            return;
        }
        ReviewJob job = claimedJob.get();
        try {
            LOGGER.info("Review job started jobId={} correlationId={}", job.id(), job.correlationId());
            jobProcessor.process(job);
            jobRepository.markCompleted(job.id());
            LOGGER.info("Review job completed jobId={} correlationId={}", job.id(), job.correlationId());
        } catch (DependencyUnavailableException | BudgetExceededException exception) {
            jobRepository.defer(job.id(), DEFER_DELAY, exception.getMessage());
            LOGGER.warn("Review job deferred jobId={} correlationId={} reason={}",
                    job.id(), job.correlationId(), exception.getMessage());
        } catch (RuntimeException exception) {
            handleFailure(job, exception);
        }
    }

    private void handleFailure(ReviewJob job, RuntimeException exception) {
        if (job.attempts() >= MAX_JOB_ATTEMPTS) {
            jobRepository.markFailed(job.id(), exception.getMessage());
            failedCounter.increment();
            LOGGER.error("Review job failed permanently jobId={} correlationId={}",
                    job.id(), job.correlationId(), exception);
            return;
        }
        jobRepository.defer(job.id(), DEFER_DELAY, exception.getMessage());
        LOGGER.warn("Review job failed and will retry jobId={} correlationId={}",
                job.id(), job.correlationId(), exception);
    }
}
