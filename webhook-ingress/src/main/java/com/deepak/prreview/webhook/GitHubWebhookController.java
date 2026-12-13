package com.deepak.prreview.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/webhooks/github")
public final class GitHubWebhookController {

    private static final Logger LOGGER = LoggerFactory.getLogger(GitHubWebhookController.class);
    private static final String SIGNATURE_HEADER = "X-Hub-Signature-256";
    private static final String DELIVERY_HEADER = "X-GitHub-Delivery";
    private static final String EVENT_HEADER = "X-GitHub-Event";
    private static final String PULL_REQUEST_EVENT = "pull_request";
    private static final Set<String> SUPPORTED_ACTIONS = Set.of("opened", "synchronize", "reopened");

    private final WebhookSignatureVerifier signatureVerifier;
    private final WebhookService webhookService;
    private final ObjectMapper objectMapper;

    public GitHubWebhookController(
            WebhookSignatureVerifier signatureVerifier,
            WebhookService webhookService,
            ObjectMapper objectMapper) {
        this.signatureVerifier = signatureVerifier;
        this.webhookService = webhookService;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    public ResponseEntity<WebhookResponse> receive(
            @RequestBody byte[] payload,
            @RequestHeader(value = SIGNATURE_HEADER, required = false) String signature,
            @RequestHeader(value = DELIVERY_HEADER, required = false) String deliveryId,
            @RequestHeader(value = EVENT_HEADER, required = false) String event,
            HttpServletRequest request) {
        String correlationId = (String) request.getAttribute(CorrelationIdFilter.CORRELATION_ATTRIBUTE);
        if (!signatureVerifier.isValid(payload, signature)) {
            LOGGER.warn("Rejected webhook with invalid signature correlationId={}", correlationId);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new WebhookResponse("rejected", null));
        }
        if (deliveryId == null || deliveryId.isBlank()) {
            return ResponseEntity.badRequest().body(new WebhookResponse("missing delivery id", null));
        }
        if (!PULL_REQUEST_EVENT.equals(event)) {
            return ResponseEntity.accepted().body(new WebhookResponse("ignored event", null));
        }
        JsonNode root = parsePayload(payload);
        String action = root.path("action").asText();
        if (!SUPPORTED_ACTIONS.contains(action)) {
            return ResponseEntity.accepted().body(new WebhookResponse("ignored action", null));
        }
        String repository = root.path("repository").path("full_name").asText();
        int pullRequestNumber = root.path("number").asInt();
        String headSha = root.path("pull_request").path("head").path("sha").asText();
        if (repository.isBlank() || pullRequestNumber < 1 || headSha.isBlank()) {
            return ResponseEntity.badRequest().body(new WebhookResponse("invalid pull request payload", null));
        }
        WebhookService.EnqueueResult result = webhookService.enqueue(
                deliveryId,
                repository,
                pullRequestNumber,
                headSha,
                correlationId);
        String status = result.duplicateDelivery() ? "duplicate" : "queued";
        String jobId = result.jobId() == null ? null : result.jobId().toString();
        return ResponseEntity.accepted().body(new WebhookResponse(status, jobId));
    }

    private JsonNode parsePayload(byte[] payload) {
        try {
            return objectMapper.readTree(new String(payload, StandardCharsets.UTF_8));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Webhook payload is not valid JSON", exception);
        }
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<WebhookResponse> handleInvalidPayload(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new WebhookResponse("invalid payload", null));
    }

    public record WebhookResponse(String status, String jobId) {
    }
}
