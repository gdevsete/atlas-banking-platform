package com.atlas.banking.audit;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
public class AuditService {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AuditService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void record(String email, String action, String entityType, UUID entityId,
                       Map<String, ?> details) {
        UUID userId = jdbc.queryForObject(
                "SELECT id FROM users WHERE email = ?", UUID.class, email);
        try {
            String json = objectMapper.writeValueAsString(details);
            jdbc.update("""
                    INSERT INTO audit_logs (user_id, action, entity_type, entity_id, details)
                    VALUES (?, ?, ?, ?, CAST(? AS JSONB))
                    """, userId, action, entityType, entityId, json);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Could not record the audit event.", exception);
        }
    }
}
