package dev.junyoung.omnia.curation.internal.repository;

import java.time.OffsetDateTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import lombok.RequiredArgsConstructor;
import dev.junyoung.omnia.curation.administration.MemoryCurationAdministration.Run;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class MemoryRunRepository {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private final JdbcClient jdbc;

	public UUID start(String trigger, OffsetDateTime scheduledAt, UUID modelId, int timeoutSeconds) {
		return jdbc.sql("""
			INSERT INTO curation.memory_run (trigger_type, scheduled_at, llm_model_id, timeout_seconds, status)
			VALUES (:trigger, :scheduled, :model, :timeout, 'RUNNING') RETURNING id
			""").param("trigger", trigger).param("scheduled", scheduledAt).param("model", modelId)
			.param("timeout", timeoutSeconds).query(UUID.class).single();
	}

	public boolean learning(UUID id, String status, String result, String error) {
		return jdbc.sql("""
			UPDATE curation.memory_run SET learning_status = :status, learning_result = CAST(:result AS jsonb),
			learning_error = :error WHERE id = :id AND status = 'RUNNING'
			""").param("status", status).param("result", result).param("error", error).param("id", id).update() > 0;
	}

	public boolean maintenance(UUID id, String status, String result, String error) {
		return jdbc.sql("""
			UPDATE curation.memory_run SET maintenance_status = :status, maintenance_result = CAST(:result AS jsonb),
			maintenance_error = :error WHERE id = :id AND status = 'RUNNING'
			""").param("status", status).param("result", result).param("error", error).param("id", id).update() > 0;
	}

	public boolean finish(UUID id, String status, String error) {
		return jdbc.sql("""
			UPDATE curation.memory_run SET status = :status, error_message = :error, finished_at = now()
			WHERE id = :id AND status = 'RUNNING'
			""").param("status", status).param("error", error).param("id", id).update() > 0;
	}

	public int failExpired() {
		return jdbc.sql("""
			UPDATE curation.memory_run SET status = 'FAILED', error_message = '실행 시간 제한 초과', finished_at = now()
			WHERE status = 'RUNNING' AND started_at + timeout_seconds * interval '1 second' < now()
			""").update();
	}

	public List<Run> list(String status, int limit, int offset) {
		return jdbc.sql("""
			SELECT * FROM curation.memory_run WHERE CAST(:status AS text) IS NULL OR status = :status
			ORDER BY started_at DESC, id DESC LIMIT :limit OFFSET :offset
			""").param("status", status).param("limit", limit).param("offset", offset)
			.query((rs, n) -> mapRun(rs)).list();
	}

	public Optional<Run> find(UUID id) {
		return jdbc.sql("SELECT * FROM curation.memory_run WHERE id = ?").param(id)
			.query((rs, n) -> mapRun(rs)).optional();
	}

	private static Run mapRun(ResultSet rs) throws SQLException {
		String learning = rs.getString("learning_result");
		String maintenance = rs.getString("maintenance_result");
		return new Run(rs.getObject("id", UUID.class), rs.getString("trigger_type"),
			rs.getObject("scheduled_at", OffsetDateTime.class), rs.getObject("llm_model_id", UUID.class),
			rs.getInt("timeout_seconds"), rs.getString("status"), rs.getString("learning_status"),
			learning == null ? null : JSON.readTree(learning), rs.getString("learning_error"),
			rs.getString("maintenance_status"), maintenance == null ? null : JSON.readTree(maintenance),
			rs.getString("maintenance_error"), rs.getString("error_message"),
			rs.getObject("started_at", OffsetDateTime.class), rs.getObject("finished_at", OffsetDateTime.class));
	}

}
