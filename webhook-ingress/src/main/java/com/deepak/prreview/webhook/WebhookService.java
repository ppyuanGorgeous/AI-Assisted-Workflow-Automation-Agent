package com.deepak.prreview.webhook;

import com.deepak.prreview.worker.DeliveryRepository;
import com.deepak.prreview.worker.ReviewJobRepository;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class WebhookService {

    private final DeliveryRepository deliveryRepository;
    private final ReviewJobRepository reviewJobRepository;
    private final RedisDeliveryDeduplicator redisDeduplicator;

    public WebhookService(
            DeliveryRepository deliveryRepository,
            ReviewJobRepository reviewJobRepository,
            RedisDeliveryDeduplicator redisDeduplicator) {
        this.deliveryRepository = deliveryRepository;
        this.reviewJobRepository = reviewJobRepository;
        this.redisDeduplicator = redisDeduplicator;
    }

    @Transactional
    public EnqueueResult enqueue(
            String deliveryId,
            String repository,
            int pullRequestNumber,
            String headSha,
            String correlationId) {
        if (redisDeduplicator.isKnown(deliveryId)) {
            return new EnqueueResult(null, true);
        }
        if (!deliveryRepository.recordIfNew(deliveryId)) {
            rememberAfterCommit(deliveryId);
            return new EnqueueResult(null, true);
        }
        UUID jobId = reviewJobRepository.enqueue(
                repository,
                pullRequestNumber,
                headSha,
                true,
                correlationId);
        rememberAfterCommit(deliveryId);
        return new EnqueueResult(jobId, false);
    }

    private void rememberAfterCommit(String deliveryId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                redisDeduplicator.remember(deliveryId);
            }
        });
    }

    public record EnqueueResult(UUID jobId, boolean duplicateDelivery) {
    }
}
