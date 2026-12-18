package com.boxaro.numbering;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Year;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentNumberService {

    private final JdbcTemplate jdbc;

    @Transactional
    public String next(UUID tenantId, DocType type) {
        int year = Year.now().getValue();
        jdbc.update("""
                INSERT INTO document_sequences (tenant_id, doc_type, year, next_value)
                VALUES (?, ?, ?, 1)
                ON CONFLICT (tenant_id, doc_type, year) DO NOTHING
                """, tenantId, type.name(), year);

        Long value = jdbc.queryForObject("""
                UPDATE document_sequences
                SET next_value = next_value + 1
                WHERE tenant_id = ? AND doc_type = ? AND year = ?
                RETURNING next_value - 1
                """, Long.class, tenantId, type.name(), year);

        return "%s-%d-%06d".formatted(type.prefix(), year, value);
    }
}
