package dev.junyoung.omnia.memory.internal.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.memory.ExperienceListItem;
import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryAudience;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
class MemoryServiceImpl implements MemoryService {
	static final int MAX_TITLE = 200;
	static final int MAX_TEXT = 4000;
	static final int MAX_QUERY = 200;
	static final int MAX_EVIDENCE = 50;
	static final int MAX_LIST = 500;
	static final int SEARCH_LIMIT = 20;

	private static final Set<String> SCOPES = Set.of("GLOBAL", "PROJECT", "MACHINE", "TOOL");
	private static final Set<String> TYPES = Set.of("PREFERENCE", "CORRECTION", "SUCCESS", "FAILURE", "EXCEPTION",
		"FEEDBACK");
	// 현재 상태 -> 액션 결과 상태. EDIT은 별도로 처리한다.
	private static final Map<String, Map<String, String>> TRANSITIONS = Map.of(
		"APPROVE", Map.of("CANDIDATE", "ACTIVE"),
		"REJECT", Map.of("CANDIDATE", "REJECTED"),
		"SUSPEND", Map.of("ACTIVE", "SUSPENDED"),
		"RESUME", Map.of("SUSPENDED", "ACTIVE"),
		"ARCHIVE", Map.of("CANDIDATE", "ARCHIVED", "ACTIVE", "ARCHIVED", "SUSPENDED", "ARCHIVED",
			"REJECTED", "ARCHIVED"));
	private static final Pattern[] CREDENTIALS = {
		Pattern.compile("(?i)\\b(api[_-]?key|secret|token|password|passwd|authorization)\\b\\s*[:=]\\s*[^\r\n]+"),
		Pattern.compile("(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]{16,}"),
		Pattern.compile("\\bsk-[A-Za-z0-9_-]{16,}"),
		Pattern.compile("\\bgh[pousr]_[A-Za-z0-9]{20,}"),
		Pattern.compile("\\bAKIA[0-9A-Z]{16}\\b"),
		Pattern.compile("(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*")
	};

	private final JdbcClient jdbc;
	private final Clock clock;

	@Override
	public UUID observe(ExperienceView e) {
		if (e == null || e.type() == null || !TYPES.contains(e.type())) {
			throw new IllegalArgumentException("unknown experience type");
		}
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO memory.experience (id, type, context, observation, feedback, project_id, task_id, agent_id, created_at)
				VALUES (:id, :type, :context, :observation, :feedback, :projectId, :taskId, :agentId, :now)
				""")
			.param("id", id)
			.param("type", e.type())
			.param("context", redact(required(e.context(), "context", MAX_TEXT)))
			.param("observation", redact(required(e.observation(), "observation", MAX_TEXT)))
			.param("feedback", e.feedback() == null || e.feedback().isBlank() ? null
				: redact(required(e.feedback(), "feedback", MAX_TEXT)))
			.param("projectId", e.projectId())
			.param("taskId", e.taskId())
			.param("agentId", e.agentId())
			.param("now", now())
			.update();
		return id;
	}

	@Override
	@Transactional(readOnly = true)
	public List<MemoryView> search(MemoryAudience audience, String query) {
		String q = query == null ? "" : query.strip();
		if (q.length() > MAX_QUERY) {
			throw new IllegalArgumentException("query is too long");
		}
		String like = "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return jdbc.sql("""
				SELECT * FROM memory.memory
				WHERE status = 'ACTIVE'
				  AND (scope = 'GLOBAL'
				    OR (scope = 'PROJECT' AND scope_key = :project)
				    OR (scope = 'MACHINE' AND scope_key = :machine)
				    OR (scope = 'TOOL' AND scope_key = :tool))
				  AND (lower(title) LIKE :like OR lower(content) LIKE :like)
				ORDER BY updated_at DESC, id
				LIMIT :limit
				""")
			.param("project", audience == null || audience.projectId() == null ? null : audience.projectId().toString())
			.param("machine", audience == null || audience.machineId() == null ? null : audience.machineId().toString())
			.param("tool", audience == null || audience.tool() == null ? null : audience.tool().strip().toLowerCase(Locale.ROOT))
			.param("like", like)
			.param("limit", SEARCH_LIMIT)
			.query(MemoryServiceImpl::memory).list();
	}

	@Override
	@Transactional(readOnly = true)
	public List<MemoryView> list() {
		return jdbc.sql("SELECT * FROM memory.memory ORDER BY updated_at DESC, id LIMIT :limit")
			.param("limit", MAX_LIST).query(MemoryServiceImpl::memory).list();
	}

	@Override
	@Transactional(readOnly = true)
	public List<ExperienceListItem> experiences() {
		return jdbc.sql("""
				SELECT x.*, (EXISTS (SELECT 1 FROM memory.learning_experience l
				                     WHERE l.experience_id = x.id AND (l.resolution IS NOT NULL OR l.status = 'DUPLICATE'))
				          OR EXISTS (SELECT 1 FROM memory.evidence v WHERE v.experience_id = x.id)) AS processed
				FROM memory.experience x ORDER BY x.created_at DESC, x.id LIMIT :limit
				""")
			.param("limit", MAX_LIST).query((rs, n) -> {
				ExperienceView e = experience(rs, n);
				return new ExperienceListItem(e.id(), e.type(), e.context(), e.observation(), e.feedback(),
					e.projectId(), e.taskId(), e.agentId(), rs.getBoolean("processed"));
			}).list();
	}

	@Override
	@Transactional(readOnly = true)
	public List<ExperienceView> evidence(UUID id) {
		if (id == null || !jdbc.sql("SELECT EXISTS (SELECT 1 FROM memory.memory WHERE id = :id)")
			.param("id", id).query(Boolean.class).single()) {
			throw new IllegalArgumentException("memory not found");
		}
		return jdbc.sql("""
				SELECT x.* FROM memory.experience x JOIN memory.evidence v ON v.experience_id = x.id
				WHERE v.memory_id = :id ORDER BY x.created_at DESC, x.id
				""")
			.param("id", id).query(MemoryServiceImpl::experience).list();
	}

	@Override
	public MemoryView propose(MemoryDraft draft, List<UUID> experienceIds) {
		Draft d = validate(draft);
		List<UUID> ids = experienceIds == null ? List.of() : experienceIds.stream().distinct().toList();
		if (ids.size() > MAX_EVIDENCE || ids.stream().anyMatch(java.util.Objects::isNull)) {
			throw new IllegalArgumentException("invalid evidence ids");
		}
		if (!ids.isEmpty() && jdbc.sql("SELECT count(*) FROM memory.experience WHERE id IN (:ids)")
			.param("ids", ids).query(Long.class).single() != ids.size()) {
			throw new IllegalArgumentException("unknown evidence id");
		}
		UUID id = UUID.randomUUID();
		OffsetDateTime now = now();
		jdbc.sql("""
				INSERT INTO memory.memory (id, title, content, scope, scope_key, status, version, created_at, updated_at)
				VALUES (:id, :title, :content, :scope, :scopeKey, 'CANDIDATE', 1, :now, :now)
				""")
			.param("id", id).param("title", d.title()).param("content", d.content())
			.param("scope", d.scope()).param("scopeKey", d.scopeKey()).param("now", now).update();
		for (UUID experienceId : ids) {
			jdbc.sql("INSERT INTO memory.evidence (memory_id, experience_id) VALUES (:m, :e)")
				.param("m", id).param("e", experienceId).update();
		}
		revision(id, 1, "PROPOSE", d, "CANDIDATE", now);
		return new MemoryView(id, d.title(), d.content(), d.scope(), d.scopeKey(), "CANDIDATE", 1);
	}

	@Override
	public MemoryView change(UUID id, int version, String action, MemoryDraft draft) {
		if (id == null || action == null) {
			throw new IllegalArgumentException("id and action are required");
		}
		boolean edit = action.equals("EDIT");
		if (!edit && !TRANSITIONS.containsKey(action)) {
			throw new IllegalArgumentException("unknown action: " + action);
		}
		if (edit != (draft != null)) {
			throw new IllegalArgumentException(edit ? "draft is required for EDIT" : "draft is only for EDIT");
		}
		Draft d = edit ? validate(draft) : null;
		MemoryView current = jdbc.sql("SELECT * FROM memory.memory WHERE id = :id FOR UPDATE")
			.param("id", id).query(MemoryServiceImpl::memory).optional()
			.orElseThrow(() -> new IllegalArgumentException("memory not found"));
		if (current.version() != version) {
			throw new ConcurrentModificationException("memory was changed");
		}
		String status;
		if (edit) {
			if (current.status().equals("ARCHIVED")) {
				throw new IllegalArgumentException("archived memory cannot be edited");
			}
			status = "CANDIDATE";
		} else {
			status = TRANSITIONS.get(action).get(current.status());
			if (status == null) {
				throw new IllegalArgumentException(action + " is not allowed for " + current.status());
			}
		}
		Draft next = edit ? d : new Draft(current.title(), current.content(), current.scope(), current.scopeKey());
		OffsetDateTime now = now();
		jdbc.sql("""
				UPDATE memory.memory SET title = :title, content = :content, scope = :scope, scope_key = :scopeKey,
				  status = :status, version = version + 1, updated_at = :now WHERE id = :id
				""")
			.param("title", next.title()).param("content", next.content()).param("scope", next.scope())
			.param("scopeKey", next.scopeKey()).param("status", status).param("now", now).param("id", id).update();
		revision(id, version + 1, action, next, status, now);
		return new MemoryView(id, next.title(), next.content(), next.scope(), next.scopeKey(), status, version + 1);
	}

	private record Draft(String title, String content, String scope, String scopeKey) {
	}

	private Draft validate(MemoryDraft draft) {
		if (draft == null) {
			throw new IllegalArgumentException("draft is required");
		}
		String title = required(draft.title(), "title", MAX_TITLE);
		String content = required(draft.content(), "content", MAX_TEXT);
		if (containsCredential(title) || containsCredential(content)) {
			throw new IllegalArgumentException("memory must not contain credentials");
		}
		if (draft.scope() == null || !SCOPES.contains(draft.scope())) {
			throw new IllegalArgumentException("unknown scope");
		}
		return new Draft(title, content, draft.scope(), scopeKey(draft.scope(), draft.scopeKey()));
	}

	private String scopeKey(String scope, String key) {
		if (scope.equals("GLOBAL")) {
			if (key != null) {
				throw new IllegalArgumentException("GLOBAL scope must not have a scopeKey");
			}
			return null;
		}
		if (key == null || key.isBlank()) {
			throw new IllegalArgumentException("scopeKey is required");
		}
		if (scope.equals("TOOL")) {
			String tool = key.strip().toLowerCase(Locale.ROOT);
			if (containsCredential(tool) || tool.length() > 100) {
				throw new IllegalArgumentException("invalid tool scopeKey");
			}
			return tool;
		}
		try {
			return UUID.fromString(key.strip()).toString();
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("scopeKey must be a UUID");
		}
	}

	private static String required(String value, String name, int max) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(name + " is required");
		}
		String v = value.strip();
		if (v.length() > max) {
			throw new IllegalArgumentException(name + " is too long");
		}
		return v;
	}

	private static boolean containsCredential(String text) {
		for (Pattern p : CREDENTIALS) {
			if (p.matcher(text).find()) {
				return true;
			}
		}
		return false;
	}

	private static String redact(String text) {
		for (Pattern p : CREDENTIALS) {
			text = p.matcher(text).replaceAll("[REDACTED]");
		}
		return text;
	}

	private void revision(UUID memoryId, int version, String action, Draft d, String status, OffsetDateTime now) {
		jdbc.sql("""
				INSERT INTO memory.revision (id, memory_id, version, action, title, content, scope, scope_key, status, created_at)
				VALUES (:id, :memory, :version, :action, :title, :content, :scope, :scopeKey, :status, :now)
				""")
			.param("id", UUID.randomUUID()).param("memory", memoryId).param("version", version)
			.param("action", action).param("title", d.title()).param("content", d.content())
			.param("scope", d.scope()).param("scopeKey", d.scopeKey()).param("status", status).param("now", now)
			.update();
	}

	private OffsetDateTime now() {
		return OffsetDateTime.now(clock);
	}

	private static MemoryView memory(ResultSet rs, int n) throws SQLException {
		return new MemoryView(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("content"),
			rs.getString("scope"), rs.getString("scope_key"), rs.getString("status"), rs.getInt("version"));
	}

	private static ExperienceView experience(ResultSet rs, int n) throws SQLException {
		return new ExperienceView(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("context"),
			rs.getString("observation"), rs.getString("feedback"), rs.getObject("project_id", UUID.class),
			rs.getObject("task_id", UUID.class), rs.getObject("agent_id", UUID.class));
	}
}
