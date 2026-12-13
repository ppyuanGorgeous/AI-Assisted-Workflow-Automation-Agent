package com.deepak.prreview.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.deepak.prreview.common.BudgetExceededException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class PersistenceAndBudgetIntegrationTest {

    private static final int REDIS_PORT = 6379;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:17.5-alpine"));

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:8.0.2-alpine"))
                    .withExposedPorts(REDIS_PORT);

    private static LettuceConnectionFactory redisConnectionFactory;
    private static ReviewJobRepository jobRepository;

    @BeforeAll
    static void setUp() {
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource());
        jdbcTemplate.execute("""
                CREATE TABLE review_job (
                    id UUID PRIMARY KEY,
                    repo VARCHAR(300) NOT NULL,
                    pr_number INTEGER NOT NULL,
                    head_sha VARCHAR(64) NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    attempts INTEGER NOT NULL,
                    dry_run BOOLEAN NOT NULL,
                    available_at TIMESTAMPTZ NOT NULL,
                    lease_until TIMESTAMPTZ,
                    failure_reason VARCHAR(2000),
                    correlation_id VARCHAR(100) NOT NULL,
                    created_at TIMESTAMPTZ NOT NULL,
                    updated_at TIMESTAMPTZ NOT NULL,
                    UNIQUE(repo, pr_number, head_sha)
                )
                """);
        jobRepository = new ReviewJobRepository(jdbcTemplate);
        redisConnectionFactory = new LettuceConnectionFactory(
                REDIS.getHost(),
                REDIS.getMappedPort(REDIS_PORT));
        redisConnectionFactory.afterPropertiesSet();
        redisConnectionFactory.start();
    }

    @AfterAll
    static void tearDown() {
        if (redisConnectionFactory != null) {
            redisConnectionFactory.destroy();
        }
    }

    @Test
    void duplicateJobKeyReturnsExistingJob() {
        UUID firstJobId = jobRepository.enqueue(
                "acme/payments", 9, "head-sha", true, "correlation-1");
        UUID secondJobId = jobRepository.enqueue(
                "acme/payments", 9, "head-sha", true, "correlation-2");

        assertThat(secondJobId).isEqualTo(firstJobId);
    }

    @Test
    void redisBudgetFailsClosedWhenLimitIsExceeded() {
        StringRedisTemplate redisTemplate = new StringRedisTemplate(redisConnectionFactory);
        redisTemplate.afterPropertiesSet();
        RedisBudgetGuard budgetGuard = new RedisBudgetGuard(redisTemplate, 10, 100);
        UUID jobId = UUID.randomUUID();

        budgetGuard.reserve(jobId, 6, 50);

        assertThatThrownBy(() -> budgetGuard.reserve(jobId, 5, 10))
                .isInstanceOf(BudgetExceededException.class);
    }

    private static DataSource dataSource() {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setUrl(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        return dataSource;
    }
}
