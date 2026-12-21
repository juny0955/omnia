package dev.junyoung.omnia.memory.internal.feedback;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.internal.CredentialRedactor;
import dev.junyoung.omnia.memory.feedback.FeedbackCommand;
import dev.junyoung.omnia.memory.feedback.FeedbackReceipt;
import dev.junyoung.omnia.memory.feedback.FeedbackView;
import dev.junyoung.omnia.memory.feedback.MemoryFeedback;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class FeedbackService implements MemoryFeedback {

	private static final String UNAVAILABLE = "피드백할 수 없는 메모리다";
	// 제공된 적이 있는 상태. 에이전트에게 제공되지 않는 메모리는 보고할 수 없다.
	private static final Set<String> SERVED = Set.of("ACTIVE", "SUSPENDED", "ARCHIVED");

	private static final Set<String> OUTCOMES = Set.of("HELPFUL", "IRRELEVANT", "INCORRECT", "OUTDATED", "CORRECTED");
	private static final int MAX_REASON = 1000;

	private final JdbcClient jdbc;

	@Override
	@Transactional
	public FeedbackReceipt submitByAgent(UUID agentId, MemoryAudience audience, FeedbackCommand command) {
		if (agentId == null || audience == null)
			throw new IllegalArgumentException("제출 에이전트와 적용 대상이 필요하다");
		if (command == null || command.memoryId() == null)
			throw new IllegalArgumentException("메모리가 필요하다");
		if (command.outcome() == null || !OUTCOMES.contains(command.outcome()))
			throw new IllegalArgumentException("결과는 " + OUTCOMES + " 중 하나여야 한다");
		String reason = command.reason() == null || command.reason().isBlank() ? null : command.reason().strip();
		if (reason != null && reason.length() > MAX_REASON)
			throw new IllegalArgumentException("이유가 너무 길다");
		if (reason != null)
			reason = CredentialRedactor.redact(reason);
		Target target = jdbc.sql("SELECT scope, scope_key, status, version FROM memory.memory WHERE id = :id")
			.param("id", command.memoryId())
			.query((rs, i) -> new Target(rs.getString("scope"), rs.getString("scope_key"), rs.getString("status"),
				rs.getInt("version")))
			.optional()
			.filter(t -> SERVED.contains(t.status()))
			.filter(t -> applies(t.scope(), t.scopeKey(), audience))
			.orElseThrow(() -> new IllegalArgumentException(UNAVAILABLE));
		if (command.version() < 1 || command.version() > target.version())
			throw new IllegalArgumentException("적용한 버전이 올바르지 않다: " + command.version());
		boolean servedAtVersion = jdbc.sql("""
				SELECT scope, scope_key, status FROM memory.revision WHERE memory_id = :id AND version = :version
				""")
			.param("id", command.memoryId()).param("version", command.version())
			.query((rs, i) -> "ACTIVE".equals(rs.getString("status"))
				&& applies(rs.getString("scope"), rs.getString("scope_key"), audience))
			.optional()
			.orElse(false);
		if (!servedAtVersion)
			throw new IllegalArgumentException(UNAVAILABLE);
		String source = "AGENT:" + agentId;
		boolean late = command.version() < target.version();
		int inserted = jdbc.sql("""
				INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome, reason)
				VALUES (:id, :memoryId, :version, :source, :outcome, :reason) ON CONFLICT DO NOTHING
				""")
			.param("id", UUID.randomUUID()).param("memoryId", command.memoryId()).param("version", command.version())
			.param("source", source).param("outcome", command.outcome()).param("reason", reason).update();
		var stored = jdbc.sql("SELECT id, outcome FROM memory.feedback WHERE memory_id = :memoryId AND memory_version = :version AND source = :source")
			.param("memoryId", command.memoryId()).param("version", command.version()).param("source", source)
			.query((rs, i) -> new Stored(rs.getObject("id", UUID.class), rs.getString("outcome"))).single();
		return new FeedbackReceipt(stored.id(), command.memoryId(), command.version(), stored.outcome(), inserted == 0, late);
	}

	@Override
	@Transactional(readOnly = true)
	public List<FeedbackView> list(UUID memoryId) {
		return jdbc.sql("""
				SELECT id, memory_id, memory_version, source, outcome, reason, created_at
				FROM memory.feedback WHERE memory_id = :id ORDER BY created_at DESC, id
				""")
			.param("id", memoryId)
			.query((rs, i) -> new FeedbackView(rs.getObject("id", UUID.class), rs.getObject("memory_id", UUID.class),
				rs.getInt("memory_version"), rs.getString("source"), rs.getString("outcome"), rs.getString("reason"),
				rs.getObject("created_at", OffsetDateTime.class)))
			.list();
	}

	/** 확인할 수 없는 범위는 적용되지 않는 것으로 본다. */
	private static boolean applies(String scope, String scopeKey, MemoryAudience audience) {
		return switch (scope) {
			case "GLOBAL" -> true;
			case "PROJECT" -> audience.projectId() != null && audience.projectId().toString().equals(scopeKey);
			case "MACHINE" -> audience.machineId() != null && audience.machineId().toString().equals(scopeKey);
			default -> false;
		};
	}

	private record Stored(UUID id, String outcome) {
	}

	private record Target(String scope, String scopeKey, String status, int version) {
	}
}
