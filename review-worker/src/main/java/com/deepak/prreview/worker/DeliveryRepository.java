package com.deepak.prreview.worker;

import org.springframework.jdbc.core.JdbcTemplate;

public final class DeliveryRepository {

    private final JdbcTemplate jdbcTemplate;

    public DeliveryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean recordIfNew(String deliveryId) {
        int insertedRows = jdbcTemplate.update("""
                INSERT INTO processed_delivery(delivery_id, created_at)
                VALUES (?, now())
                ON CONFLICT DO NOTHING
                """, deliveryId);
        return insertedRows == 1;
    }
}
