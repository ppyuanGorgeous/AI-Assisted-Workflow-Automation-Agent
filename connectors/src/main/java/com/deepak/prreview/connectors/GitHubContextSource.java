package com.deepak.prreview.connectors;

import com.deepak.prreview.common.AgentException;
import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

public final class GitHubContextSource implements ContextSource {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final int CIRCUIT_BREAKER_WINDOW = 20;
    private static final int CIRCUIT_BREAKER_MINIMUM_CALLS = 10;
    private static final float CIRCUIT_BREAKER_FAILURE_RATE = 50.0f;
    private static final String API_VERSION = "2022-11-28";
    private static final String RATE_LIMIT_REMAINING_HEADER = "X-RateLimit-Remaining";
    private static final String RATE_LIMIT_RESET_HEADER = "X-RateLimit-Reset";
    private static final long RATE_LIMIT_LOW_WATERMARK = 20;
    private static final Duration MAX_PROACTIVE_BACKOFF = Duration.ofSeconds(30);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final ResilientExecutor resilientExecutor;
    private final AtomicLong rateLimitRemaining = new AtomicLong(-1);

    public GitHubContextSource(
            String baseUrl,
            String token,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("GITHUB_TOKEN is required for live mode");
        }
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(REQUEST_TIMEOUT);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", API_VERSION)
                .build();
        this.objectMapper = objectMapper;
        CircuitBreakerConfig breakerConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(CIRCUIT_BREAKER_WINDOW)
                .minimumNumberOfCalls(CIRCUIT_BREAKER_MINIMUM_CALLS)
                .failureRateThreshold(CIRCUIT_BREAKER_FAILURE_RATE)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build();
        CircuitBreaker circuitBreaker = CircuitBreaker.of("github", breakerConfig);
        this.resilientExecutor = new ResilientExecutor("github", circuitBreaker);
        Gauge.builder("git_api_rate_limit_remaining", rateLimitRemaining, AtomicLong::get)
                .register(meterRegistry);
        Gauge.builder("circuit_breaker_state", circuitBreaker, this::breakerState)
                .tag("dependency", "github")
                .register(meterRegistry);
    }

    @Override
    public PullRequestMetadata fetchMetadata(PullRequestRef reference) {
        JsonNode root = getJson(pullRequestPath(reference));
        List<String> labels = new ArrayList<>();
        for (JsonNode labelNode : root.path("labels")) {
            labels.add(labelNode.path("name").asText());
        }
        return new PullRequestMetadata(
                reference,
                root.path("title").asText(),
                root.path("body").asText(""),
                root.path("user").path("login").asText(),
                root.path("base").path("sha").asText(),
                root.path("head").path("sha").asText(),
                labels);
    }

    @Override
    public List<ChangedFile> listChangedFiles(PullRequestRef reference) {
        JsonNode root = getJson(pullRequestPath(reference) + "/files?per_page=100");
        List<ChangedFile> changedFiles = new ArrayList<>();
        for (JsonNode fileNode : root) {
            changedFiles.add(new ChangedFile(
                    fileNode.path("filename").asText(),
                    fileNode.path("status").asText(),
                    fileNode.path("additions").asInt(),
                    fileNode.path("deletions").asInt(),
                    fileNode.path("patch").asText("")));
        }
        return changedFiles;
    }

    @Override
    public String fetchDiff(PullRequestRef reference) {
        org.springframework.http.ResponseEntity<String> response = resilientExecutor.execute(() -> restClient.get()
                .uri(pullRequestPath(reference))
                .header(HttpHeaders.ACCEPT, "application/vnd.github.diff")
                .retrieve()
                .toEntity(String.class));
        observeRateLimit(response.getHeaders());
        return response.getBody();
    }

    @Override
    public String fetchFileContents(PullRequestRef reference, String path, String ref) {
        String uri = "/repos/" + reference.repositoryKey() + "/contents/" + path + "?ref=" + ref;
        JsonNode root = getJson(uri);
        String encodedContent = root.path("content").asText().replace("\n", "");
        return new String(Base64.getDecoder().decode(encodedContent), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    public List<String> searchRepository(PullRequestRef reference, String query) {
        String encodedQuery = java.net.URLEncoder.encode(
                query + " repo:" + reference.repositoryKey(),
                java.nio.charset.StandardCharsets.UTF_8);
        JsonNode root = getJson("/search/code?q=" + encodedQuery + "&per_page=20");
        List<String> paths = new ArrayList<>();
        for (JsonNode itemNode : root.path("items")) {
            paths.add(itemNode.path("path").asText());
        }
        return paths;
    }

    @Override
    public void postReviewComment(PullRequestRef reference, String headSha, String body) {
        String path = pullRequestPath(reference) + "/reviews";
        resilientExecutor.execute(() -> {
            restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ReviewBody(headSha, body, "COMMENT"))
                    .retrieve()
                    .toBodilessEntity();
            return Boolean.TRUE;
        });
    }

    private JsonNode getJson(String path) {
        org.springframework.http.ResponseEntity<String> response = resilientExecutor.execute(() -> restClient.get()
                .uri(URI.create(path))
                .retrieve()
                .toEntity(String.class));
        observeRateLimit(response.getHeaders());
        String responseBody = response.getBody();
        try {
            return objectMapper.readTree(responseBody);
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new AgentException("GitHub returned invalid JSON", exception);
        }
    }

    private String pullRequestPath(PullRequestRef reference) {
        return "/repos/" + reference.repositoryKey() + "/pulls/" + reference.pullRequestNumber();
    }

    private void observeRateLimit(HttpHeaders headers) {
        long remaining = parseLongHeader(headers, RATE_LIMIT_REMAINING_HEADER, -1);
        rateLimitRemaining.set(remaining);
        if (remaining < 0 || remaining >= RATE_LIMIT_LOW_WATERMARK) {
            return;
        }
        long resetEpochSeconds = parseLongHeader(headers, RATE_LIMIT_RESET_HEADER, 0);
        long delaySeconds = Math.max(0, resetEpochSeconds - java.time.Instant.now().getEpochSecond());
        long boundedDelaySeconds = Math.min(delaySeconds, MAX_PROACTIVE_BACKOFF.toSeconds());
        if (boundedDelaySeconds == 0) {
            return;
        }
        try {
            Thread.sleep(Duration.ofSeconds(boundedDelaySeconds));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AgentException("Interrupted during GitHub rate-limit backoff", exception);
        }
    }

    private long parseLongHeader(HttpHeaders headers, String name, long defaultValue) {
        String value = headers.getFirst(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }

    private double breakerState(CircuitBreaker circuitBreaker) {
        return circuitBreaker.getState().ordinal();
    }

    private record ReviewBody(String commitId, String body, String event) {
    }
}
