package com.motogear.dropshopback.diagnostics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class DtcCatalogRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public DtcCatalogRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public List<Entry> findAll() {
        return jdbc.query(
                "SELECT bike_model, guide FROM dtc_guides ORDER BY bike_model, code",
                (row, index) -> new Entry(row.getString("bike_model"), readGuide(row.getString("guide")))
        );
    }

    public void insert(String model, DtcGuide guide) throws JsonProcessingException {
        jdbc.update("INSERT INTO dtc_guides (bike_model, code, guide) VALUES (?, ?, ?)",
                model, guide.code(), json.writeValueAsString(guide));
    }

    public boolean update(String model, DtcGuide guide) throws JsonProcessingException {
        int matched = jdbc.update("UPDATE dtc_guides SET guide = ? WHERE bike_model = ? AND code = ?",
                json.writeValueAsString(guide), model, guide.code());
        if (matched > 0) {
            return true;
        }
        // Some MySQL configurations count only changed rows.
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM dtc_guides WHERE bike_model = ? AND code = ?)",
                Boolean.class, model, guide.code()));
    }

    private DtcGuide readGuide(String value) {
        try {
            return json.readValue(value, DtcGuide.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored DTC guide", e);
        }
    }

    public record Entry(String model, DtcGuide guide) {}
}
