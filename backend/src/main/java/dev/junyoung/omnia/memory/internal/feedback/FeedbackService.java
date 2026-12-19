package dev.junyoung.omnia.memory.internal.feedback;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.FeedbackCount;
import dev.junyoung.omnia.memory.feedback.FeedbackOutcome;
import dev.junyoung.omnia.memory.feedback.FeedbackReceipt;
import dev.junyoung.omnia.memory.feedback.FeedbackSignal;
import dev.junyoung.omnia.memory.feedback.FeedbackView;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class FeedbackService implements MemoryFeedback {

	private static final String UNAVAILABLE = "피드백할 수 없는 메모리다";
	private static final String NIL = "00000000-0000-0000-0000-000000000000";

	private final JdbcClient jdbc;

	@Override
	@Transactional
	public FeedbackReceipt submitByAgent(UUID agentId, MemoryAudience audience, FeedbackCommand command) {
		if (agentId == null || audience == null)
			throw new IllegalArgumentException("제출 에이전트와 적용 대상이 필요하다");
		return submit("AGENT", agentId, "MCP", audience, command);
	}

	@Override
	@Transactional
	public FeedbackReceipt submitByUser(FeedbackCommand command) {
		return submit("USER", null, "ADMIN", null, command);
	}

	private FeedbackReceipt submit(String submitterType, UUID submitterId, String source, MemoryAudience audience,
		FeedbackCommand command) {
		if (command == null || command.memoryId() == null || command.outcome() == null)
			throw new IllegalArgumentException("메모리와 결과가 필요하다");
		Target target = jdbc.sql("SELECT scope, scope_key, status, version FROM memory.memory WHERE id = :id")
			.param("id", command.memoryId())
			.query((rs, i) -> new Target(rs.getString("scope"), rs.getString("scope_key"), rs.getString("status"),
				rs.getInt("version")))
			.optional()
			.filter(t -> FeedbackRules.acceptsStatus(t.status()))
			.filter(t -> audience == null || FeedbackRules.applies(t.scope(), t.scopeKey(), audience))
			.orElseThrow(() -> new IllegalArgumentException(UNAVAILABLE));
		if (command.version() < 1 || command.version() > target.version())
			throw new IllegalArgumentException("적용한 버전이 올바르지 않다: " + command.version());
		boolean servedAtVersion = jdbc.sql("""
				SELECT scope, scope_key, status FROM memory.revision WHERE memory_id = :id AND version = :version
				""")
			.param("id", command.memoryId()).param("version", command.version())
			.query((rs, i) -> "ACTIVE".equals(rs.getString("status"))
				&& (audience == null || FeedbackRules.applies(rs.getString("scope"), rs.getString("scope_key"), audience)))
			.optional()
			.orElse(false);
		if (!servedAtVersion)
			throw new IllegalArgumentException(UNAVAILABLE);
		String reason = FeedbackRules.cleanReason(command.reason());
		String dedupKey = FeedbackRules.dedupKey(command, reason);
		UUID id = UUID.randomUUID();
		boolean late = command.version() < target.version();
		int inserted = jdbc.sql("""
				INSERT INTO memory.feedback (id, memory_id, memory_version, task_id, submitter_type, submitter_id,
				                             source, outcome, reason, dedup_key)
				VALUES (:id, :memoryId, :version, :taskId, :type, :submitterId, :source, :outcome, :reason, :key)
				ON CONFLICT DO NOTHING
				""")
			.param("id", id).param("memoryId", command.memoryId()).param("version", command.version())
			.param("taskId", command.taskId()).param("type", submitterType).param("submitterId", submitterId)
			.param("source", source).param("outcome", command.outcome().name()).param("reason", reason)
			.param("key", dedupKey)
			.update();
		if (inserted == 1)
			return new FeedbackReceipt(id, command.memoryId(), command.version(), command.outcome(), false, late);
		return jdbc.sql("""
				SELECT id, outcome FROM memory.feedback
				WHERE memory_id = :memoryId AND memory_version = :version AND submitter_type = :type
				  AND COALESCE(submitter_id, CAST(:nil AS uuid)) = COALESCE(CAST(:submitterId AS uuid), CAST(:nil AS uuid))
				  AND dedup_key = :key
				""")
			.param("memoryId", command.memoryId()).param("version", command.version()).param("type", submitterType)
			.param("submitterId", submitterId).param("nil", NIL).param("key", dedupKey)
			.query((rs, i) -> new FeedbackReceipt(rs.getObject("id", UUID.class), command.memoryId(), command.version(),
				FeedbackOutcome.valueOf(rs.getString("outcome")), true, late))
			.single();
	}

	@Override
	@Transactional(readOnly = true)
	public List<FeedbackView> list(UUID memoryId) {
		return jdbc.sql("""
				SELECT id, memory_id, memory_version, task_id, submitter_type, submitter_id, source, outcome, reason, created_at
				FROM memory.feedback WHERE memory_id = :id ORDER BY created_at DESC, id
				""")
			.param("id", memoryId)
			.query((rs, i) -> new FeedbackView(rs.getObject("id", UUID.class), rs.getObject("memory_id", UUID.class),
				rs.getInt("memory_version"), rs.getObject("task_id", UUID.class), rs.getString("submitter_type"),
				rs.getObject("submitter_id", UUID.class), rs.getString("source"),
				FeedbackOutcome.valueOf(rs.getString("outcome")), rs.getString("reason"),
				rs.getObject("created_at", OffsetDateTime.class)))
			.list();
	}

	@Override
	@Transactional(readOnly = true)
	public List<FeedbackCount> summary(UUID memoryId) {
		return jdbc.sql("""
				SELECT memory_version, outcome, submitter_type, count(*) AS n FROM memory.feedback
				WHERE memory_id = :id GROUP BY memory_version, outcome, submitter_type
				ORDER BY memory_version DESC, outcome, submitter_type
				""")
			.param("id", memoryId)
			.query((rs, i) -> new FeedbackCount(rs.getInt("memory_version"), FeedbackOutcome.valueOf(rs.getString("outcome")),
				rs.getString("submitter_type"), rs.getInt("n")))
			.list();
	}

	@Override
	@Transactional(readOnly = true)
	public List<FeedbackSignal> signals(int minCount) {
		return jdbc.sql("""
				SELECT f.memory_id, f.memory_version, f.outcome, count(*) AS n,
				       count(*) FILTER (WHERE f.submitter_type = 'USER') AS users, max(f.created_at) AS last_at
				FROM memory.feedback f
				JOIN memory.memory m ON m.id = f.memory_id AND m.version = f.memory_version AND m.status = 'ACTIVE'
				WHERE f.outcome IN ('INCORRECT', 'OUTDATED', 'CORRECTED')
				GROUP BY f.memory_id, f.memory_version, f.outcome
				HAVING count(*) >= :min
				ORDER BY max(f.created_at) DESC
				""")
			.param("min", Math.max(1, minCount))
			.query((rs, i) -> new FeedbackSignal(rs.getObject("memory_id", UUID.class), rs.getInt("memory_version"),
				FeedbackOutcome.valueOf(rs.getString("outcome")), rs.getInt("n"), rs.getInt("users"),
				rs.getObject("last_at", OffsetDateTime.class)))
			.list();
	}

	private record Target(String scope, String scopeKey, String status, int version) {
	}
}
