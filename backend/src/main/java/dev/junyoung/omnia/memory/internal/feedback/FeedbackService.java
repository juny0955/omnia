package dev.junyoung.omnia.memory.internal.feedback;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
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
		if (command.requestId() != null && (command.requestId().isBlank() || command.requestId().length() > 200))
			throw new IllegalArgumentException("요청 식별자가 올바르지 않다");
		String source = "AGENT:" + agentId;
		String requestKey = command.requestId() != null ? "id:" + hash(command.requestId())
			: "auto:" + hash(command.memoryId().toString(), Integer.toString(command.version()), source,
				command.taskId() == null ? null : command.taskId().toString(), command.outcome(), reason);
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
		int inserted = jdbc.sql("""
				INSERT INTO memory.feedback (id, memory_id, memory_version, source, outcome, reason, task_id, request_key)
				VALUES (:id, :memoryId, :version, :source, :outcome, :reason, :taskId, :requestKey)
				ON CONFLICT (source, request_key) DO NOTHING
				""")
			.param("id", UUID.randomUUID()).param("memoryId", command.memoryId()).param("version", command.version())
			.param("source", source).param("outcome", command.outcome()).param("reason", reason)
			.param("taskId", command.taskId()).param("requestKey", requestKey).update();
		var stored = jdbc.sql("""
				SELECT f.id, f.memory_id, f.memory_version, f.outcome, m.version AS current_version
				FROM memory.feedback f JOIN memory.memory m ON m.id = f.memory_id
				WHERE f.source = :source AND f.request_key = :requestKey
				""")
			.param("source", source).param("requestKey", requestKey)
			.query((rs, i) -> new FeedbackReceipt(rs.getObject("id", UUID.class), rs.getObject("memory_id", UUID.class),
				rs.getInt("memory_version"), rs.getString("outcome"), inserted == 0,
				rs.getInt("memory_version") < rs.getInt("current_version"))).single();
		return stored;
	}

	@Override
	@Transactional(readOnly = true)
	public List<FeedbackView> list(UUID memoryId) {
		return jdbc.sql("""
				SELECT id, memory_id, memory_version, source, outcome, reason, created_at, task_id
				FROM memory.feedback WHERE memory_id = :id ORDER BY created_at DESC, id
				""")
			.param("id", memoryId)
			.query((rs, i) -> new FeedbackView(rs.getObject("id", UUID.class), rs.getObject("memory_id", UUID.class),
				rs.getInt("memory_version"), rs.getString("source"), rs.getString("outcome"), rs.getString("reason"),
				rs.getObject("created_at", OffsetDateTime.class), rs.getObject("task_id", UUID.class)))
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

	private static String hash(String... values) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			for (String value : values) {
				byte[] bytes = value == null ? null : value.getBytes(StandardCharsets.UTF_8);
				digest.update(ByteBuffer.allocate(4).putInt(bytes == null ? -1 : bytes.length).array());
				if (bytes != null)
					digest.update(bytes);
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private record Target(String scope, String scopeKey, String status, int version) {
	}
}
