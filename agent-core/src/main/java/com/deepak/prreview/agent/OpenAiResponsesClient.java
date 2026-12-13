package com.deepak.prreview.agent;

import com.deepak.prreview.common.AgentException;
import com.deepak.prreview.common.DependencyUnavailableException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

public final class OpenAiResponsesClient implements LlmClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(90);
    private static final int MAX_RETRY_ATTEMPTS = 4;
    private static final int BREAKER_WINDOW_SIZE = 20;
    private static final int BREAKER_MINIMUM_CALLS = 10;
    private static final float BREAKER_FAILURE_RATE = 50.0f;
    private static final String RESPONSES_PATH = "/v1/responses";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;
    private final long inputTokenCostMicrosPerMillion;
    private final long outputTokenCostMicrosPerMillion;
    private final Retry retry;
    private final CircuitBreaker circuitBreaker;

    public OpenAiResponsesClient(
            String baseUrl,
            String apiKey,
            String model,
            long inputTokenCostMicrosPerMillion,
            long outputTokenCostMicrosPerMillion,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("OPENAI_API_KEY is required for live mode");
        }
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(REQUEST_TIMEOUT);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.objectMapper = objectMapper;
        this.model = model;
        this.inputTokenCostMicrosPerMillion = inputTokenCostMicrosPerMillion;
        this.outputTokenCostMicrosPerMillion = outputTokenCostMicrosPerMillion;
        this.retry = createRetry();
        this.circuitBreaker = createCircuitBreaker();
        Gauge.builder("circuit_breaker_state", circuitBreaker, this::breakerState)
                .tag("dependency", "openai")
                .register(meterRegistry);
    }

    @Override
    public LlmTurn next(LlmRequest request) {
        long startedNanos = System.nanoTime();
        ObjectNode requestBody = buildRequestBody(request);
        String responseBody = executeGuarded(() -> restClient.post()
                .uri(RESPONSES_PATH)
                .body(requestBody)
                .retrieve()
                .body(String.class));
        long latencyMillis = Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
        return parseResponse(responseBody, latencyMillis);
    }

    private ObjectNode buildRequestBody(LlmRequest request) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", model);
        root.put("instructions", request.instructions());
        root.set("input", buildInput(request.messages()));
        root.put("max_output_tokens", request.maxOutputTokens());
        root.set("tools", buildTools(request.toolSchemas()));
        root.set("text", buildStructuredOutputFormat());
        return root;
    }

    private ArrayNode buildTools(Map<String, JsonNode> toolSchemas) {
        ArrayNode tools = objectMapper.createArrayNode();
        for (Map.Entry<String, JsonNode> entry : toolSchemas.entrySet()) {
            ObjectNode tool = tools.addObject();
            tool.put("type", "function");
            tool.put("name", entry.getKey());
            tool.put("description", "Approved pull request review tool: " + entry.getKey());
            tool.set("parameters", entry.getValue());
            tool.put("strict", true);
        }
        return tools;
    }

    private ObjectNode buildStructuredOutputFormat() {
        ObjectNode text = objectMapper.createObjectNode();
        ObjectNode format = text.putObject("format");
        format.put("type", "json_schema");
        format.put("name", "pull_request_review");
        format.put("strict", true);
        ObjectNode schema = format.putObject("schema");
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        ObjectNode findings = schema.putObject("properties").putObject("findings");
        findings.put("type", "array");
        ObjectNode finding = findings.putObject("items");
        finding.put("type", "object");
        finding.put("additionalProperties", false);
        ObjectNode properties = finding.putObject("properties");
        properties.putObject("dimension").put("type", "string");
        properties.putObject("severity").put("type", "string");
        properties.putObject("filePath").put("type", "string");
        properties.putObject("line").put("type", "integer");
        properties.putObject("problem").put("type", "string");
        properties.putObject("impact").put("type", "string");
        properties.putObject("fix").put("type", "string");
        ArrayNode findingRequired = finding.putArray("required");
        String[] requiredFields = {
            "dimension", "severity", "filePath", "line", "problem", "impact", "fix"
        };
        for (String requiredField : requiredFields) {
            findingRequired.add(requiredField);
        }
        schema.putArray("required").add("findings");
        return text;
    }

    private ArrayNode buildInput(List<LlmMessage> messages) {
        ArrayNode input = objectMapper.createArrayNode();
        for (LlmMessage message : messages) {
            ObjectNode inputItem = input.addObject();
            if ("tool".equals(message.role())) {
                inputItem.put("type", "function_call_output");
                inputItem.put("call_id", message.toolCallId());
                inputItem.put("output", message.content());
                continue;
            }
            inputItem.put("role", message.role());
            inputItem.put("content", message.content());
        }
        return input;
    }

    private LlmTurn parseResponse(String responseBody, long latencyMillis) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            List<ToolCall> toolCalls = parseToolCalls(root.path("output"));
            String finalJson = parseFinalJson(root.path("output"));
            int inputTokens = root.path("usage").path("input_tokens").asInt();
            int outputTokens = root.path("usage").path("output_tokens").asInt();
            long costMicros = calculateCostMicros(inputTokens, outputTokens);
            return new LlmTurn(
                    toolCalls,
                    finalJson,
                    inputTokens,
                    outputTokens,
                    costMicros,
                    latencyMillis);
        } catch (JsonProcessingException exception) {
            throw new AgentException("OpenAI returned invalid JSON", exception);
        }
    }

    private List<ToolCall> parseToolCalls(JsonNode outputItems) throws JsonProcessingException {
        List<ToolCall> toolCalls = new ArrayList<>();
        for (JsonNode outputItem : outputItems) {
            if ("function_call".equals(outputItem.path("type").asText())) {
                JsonNode arguments = objectMapper.readTree(outputItem.path("arguments").asText("{}"));
                toolCalls.add(new ToolCall(
                        outputItem.path("call_id").asText(),
                        outputItem.path("name").asText(),
                        arguments));
            }
        }
        return toolCalls;
    }

    private String parseFinalJson(JsonNode outputItems) {
        for (JsonNode outputItem : outputItems) {
            if (!"message".equals(outputItem.path("type").asText())) {
                continue;
            }
            for (JsonNode contentItem : outputItem.path("content")) {
                if ("output_text".equals(contentItem.path("type").asText())) {
                    return contentItem.path("text").asText();
                }
            }
        }
        return null;
    }

    private long calculateCostMicros(int inputTokens, int outputTokens) {
        long inputCost = inputTokens * inputTokenCostMicrosPerMillion / 1_000_000L;
        long outputCost = outputTokens * outputTokenCostMicrosPerMillion / 1_000_000L;
        return inputCost + outputCost;
    }

    private <T> T executeGuarded(Supplier<T> operation) {
        Supplier<T> guardedOperation = CircuitBreaker.decorateSupplier(circuitBreaker, operation);
        Supplier<T> retriedOperation = Retry.decorateSupplier(retry, guardedOperation);
        try {
            return retriedOperation.get();
        } catch (CallNotPermittedException exception) {
            throw new DependencyUnavailableException("OpenAI circuit breaker is open", exception);
        } catch (RuntimeException exception) {
            throw new DependencyUnavailableException("OpenAI request failed after retries", exception);
        }
    }

    private Retry createRetry() {
        IntervalFunction intervalFunction = IntervalFunction.ofExponentialRandomBackoff(
                Duration.ofMillis(500),
                2.0,
                0.5);
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(MAX_RETRY_ATTEMPTS)
                .intervalFunction(intervalFunction)
                .build();
        return Retry.of("openai", config);
    }

    private CircuitBreaker createCircuitBreaker() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(BREAKER_WINDOW_SIZE)
                .minimumNumberOfCalls(BREAKER_MINIMUM_CALLS)
                .failureRateThreshold(BREAKER_FAILURE_RATE)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build();
        return CircuitBreaker.of("openai", config);
    }

    private double breakerState(CircuitBreaker dependencyCircuitBreaker) {
        return dependencyCircuitBreaker.getState().ordinal();
    }
}
