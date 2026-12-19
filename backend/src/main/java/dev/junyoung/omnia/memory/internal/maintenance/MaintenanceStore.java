package dev.junyoung.omnia.memory.internal.maintenance;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.memory.ExperienceView;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class MaintenanceStore {

	record Finding(UUID id, String kind, UUID memoryId, String reason) {
	}

	private final JdbcClient jdbc;

	List<Finding> openFindings() {
		return jdbc.sql("""
			SELECT id, kind, memory_id, reason FROM memory.learning_finding
			WHERE status = 'OPEN' ORDER BY created_at, id""")
			.query((rs, n) -> new Finding(rs.getObject("id", UUID.class), rs.getString("kind"),
				rs.getObject("memory_id", UUID.class), rs.getString("reason")))
			.list();
	}

	List<ExperienceView> experiences(UUID findingId) {
		return jdbc.sql("""
			SELECT e.* FROM memory.learning_experience l JOIN memory.experience e ON e.id = l.experience_id
			WHERE l.finding_id = ? ORDER BY l.created_at, e.id""").param(findingId)
			.query((rs, n) -> new ExperienceView(rs.getObject("id", UUID.class), rs.getString("type"),
				rs.getString("context"), rs.getString("observation"), rs.getString("feedback"),
				rs.getObject("project_id", UUID.class), rs.getObject("task_id", UUID.class),
				rs.getObject("agent_id", UUID.class)))
			.list();
	}

	boolean handled(String key) {
		return jdbc.sql("SELECT count(*) FROM memory.maintenance_analysis WHERE input_key = ?").param(key)
			.query(Integer.class).single() > 0;
	}

	boolean hasPending(UUID memoryId) {
		return jdbc.sql("""
			SELECT count(*) FROM memory.proposal_source s JOIN memory.proposal p ON p.id = s.proposal_id
			WHERE p.status = 'PENDING' AND s.memory_id = ?""").param(memoryId).query(Integer.class).single() > 0;
	}

	/** proposalId가 null이면 변경할 것이 없다고 판단했거나 판단을 제안으로 옮길 수 없었던 입력이다. */
	void record(String key, UUID memoryId, int version, UUID proposalId) {
		jdbc.sql("""
			INSERT INTO memory.maintenance_analysis (input_key, memory_id, memory_version, proposal_id)
			VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING""")
			.params(key, memoryId, version, proposalId).update();
	}
}
