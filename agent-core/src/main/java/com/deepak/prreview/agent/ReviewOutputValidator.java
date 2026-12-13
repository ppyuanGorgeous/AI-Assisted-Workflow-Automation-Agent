package com.deepak.prreview.agent;

import com.deepak.prreview.common.AgentException;
import com.deepak.prreview.common.ReviewFinding;
import com.deepak.prreview.common.ReviewOutput;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class ReviewOutputValidator {

    private final ObjectMapper objectMapper;

    public ReviewOutputValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ReviewOutput parse(String outputJson) {
        try {
            ReviewOutput output = objectMapper.readValue(outputJson, ReviewOutput.class);
            for (ReviewFinding finding : output.findings()) {
                validateFinding(finding);
            }
            return output;
        } catch (JsonProcessingException exception) {
            throw new AgentException("LLM returned invalid review JSON", exception);
        }
    }

    private void validateFinding(ReviewFinding finding) {
        if (finding.dimension() == null
                || finding.severity() == null
                || finding.filePath() == null
                || finding.filePath().isBlank()
                || finding.line() < 1
                || finding.problem() == null
                || finding.problem().isBlank()
                || finding.impact() == null
                || finding.impact().isBlank()
                || finding.fix() == null
                || finding.fix().isBlank()) {
            throw new AgentException("LLM review finding failed schema validation");
        }
    }
}
