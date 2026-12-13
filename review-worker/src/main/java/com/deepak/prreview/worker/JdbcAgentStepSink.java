package com.deepak.prreview.worker;

import com.deepak.prreview.agent.AgentStep;
import com.deepak.prreview.agent.AgentStepSink;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcAgentStepSink implements AgentStepSink {

    private final JdbcTemplate jdbcTemplate;

    public JdbcAgentStepSink(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void record(AgentStep step) {
        jdbcTemplate.update("""
                INSERT INTO agent_step(
                    id, job_id, iteration, tool_name, tool_args_json,
                    tool_result_summary, tokens_input, tokens_output,
                    cost_micros, latency_ms, trace_id, created_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, now())
                """,
                step.jobId(),
                step.iteration(),
                step.toolName(),
                step.toolArguments().toString(),
                step.toolResultSummary(),
                step.tokensInput(),
                step.tokensOutput(),
                step.costMicros(),
                step.latencyMillis(),
                step.traceId());
    }
}
