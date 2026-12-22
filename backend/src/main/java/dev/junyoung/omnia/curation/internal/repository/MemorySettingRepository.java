package dev.junyoung.omnia.curation.internal.repository;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class MemorySettingRepository {
	private final JdbcClient jdbc;

	public record Setting(boolean enabled, String cron, String zone, UUID modelId, int timeoutSeconds,
		OffsetDateTime updatedAt) {}

	public Setting get() {
		return jdbc.sql("SELECT * FROM curation.memory_setting WHERE id = TRUE")
			.query((rs, n) -> new Setting(rs.getBoolean("enabled"), rs.getString("cron"), rs.getString("zone"),
				rs.getObject("llm_model_id", UUID.class), rs.getInt("timeout_seconds"),
				rs.getObject("updated_at", OffsetDateTime.class))).single();
	}

	public void update(Setting setting) {
		jdbc.sql("""
			UPDATE curation.memory_setting SET enabled = :enabled, cron = :cron, zone = :zone,
			llm_model_id = :model, timeout_seconds = :timeout, updated_at = now() WHERE id = TRUE
			""").param("enabled", setting.enabled()).param("cron", setting.cron()).param("zone", setting.zone())
			.param("model", setting.modelId()).param("timeout", setting.timeoutSeconds()).update();
	}
}
