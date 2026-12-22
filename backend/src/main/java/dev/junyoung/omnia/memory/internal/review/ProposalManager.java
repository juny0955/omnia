package dev.junyoung.omnia.memory.internal.review;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MaintenanceRequest;
import dev.junyoung.omnia.memory.MaintenanceService;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalDetail;
import dev.junyoung.omnia.memory.ProposalEvent;
import dev.junyoung.omnia.memory.ProposalNotFoundException;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.ProposalView;
import dev.junyoung.omnia.memory.SourceRef;

import lombok.RequiredArgsConstructor;

/** 기준 version 검증과 적용을 한 트랜잭션에서 한다. 하나라도 실패하면 제안과 기억 모두 그대로 남는다. */
@Service
@RequiredArgsConstructor
class ProposalManager implements ProposalService, MaintenanceService {

	private static final int MAX_EVIDENCE = 50;
	private static final String CREATE = "CREATE";
	private static final String EDIT = "EDIT";
	private static final Set<String> ORIGINS = Set.of("ADMIN", "ANALYZER");
	// 제안 action -> 대상 기억이 있어야 하는 상태
	private static final Map<String, Set<String>> TARGET_STATUS = Map.of(
		EDIT, Set.of("ACTIVE", "SUSPENDED"),
		"SUSPEND", Set.of("ACTIVE"),
		"RESUME", Set.of("SUSPENDED"),
		"ARCHIVE", Set.of("ACTIVE", "SUSPENDED"));

	private static final RowMapper<ExperienceView> EXPERIENCE = (rs, n) -> new ExperienceView(
		rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("context"), rs.getString("observation"),
		rs.getString("feedback"), rs.getObject("project_id", UUID.class), rs.getObject("task_id", UUID.class),
		rs.getObject("agent_id", UUID.class));
	private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
		rs.getString("action"), rs.getObject("memory_id", UUID.class), (Integer) rs.getObject("base_version"),
		rs.getString("status"), rs.getInt("version"), rs.getString("reason"), rs.getBoolean("user_authored"),
		rs.getObject("created_at", OffsetDateTime.class), rs.getObject("decided_at", OffsetDateTime.class),
		new MemoryDraft(rs.getString("title"), rs.getString("content"), rs.getString("scope"), rs.getString("scope_key")));

	private record Row(UUID id, String action, UUID memoryId, Integer baseVersion, String status, int version,
		String reason, boolean userAuthored, OffsetDateTime createdAt, OffsetDateTime decidedAt, MemoryDraft draft) {
	}

	private final JdbcClient jdbc;
	private final MemoryService memory;

	@Override
	@Transactional(readOnly = true)
	public List<ProposalView> pending() {
		return jdbc.sql("SELECT * FROM memory.proposal WHERE status = 'PENDING' ORDER BY created_at, id")
			.query(ROW).list().stream().map(row -> view(row, false)).toList();
	}

	@Override
	@Transactional(readOnly = true)
	public ProposalView get(UUID id) {
		return view(find(id).orElseThrow(() -> new ProposalNotFoundException(id)), true);
	}

	@Override
	@Transactional(readOnly = true)
	public ProposalDetail detail(UUID id) {
		Row row = find(id).orElseThrow(() -> new ProposalNotFoundException(id));
		List<MemoryDraft> outputs = hasDraft(row.action()) ? List.of(row.draft()) : List.of();
		List<SourceRef> sources = row.baseVersion() == null ? List.of()
			: List.of(new SourceRef(row.memoryId(), row.baseVersion()));
		MemoryDraft was = beforeRevision(row).orElse(null);
		return new ProposalDetail(view(row, true), outputs, sources, history(row), was == null ? null : was.scope(),
			was == null ? null : was.scopeKey());
	}

	@Override
	@Transactional
	public ProposalView propose(MemoryDraft draft, List<UUID> experienceIds, boolean userAuthored) {
		MemoryDraft d = memory.check(draft);
		UUID id = insert(CREATE, null, null, userAuthored, d, "", experienceIds);
		return view(find(id).orElseThrow(), true);
	}

	@Override
	@Transactional
	public void attachEvidence(UUID id, List<UUID> experienceIds) {
		Row row = lockRow(id).orElseThrow(() -> new ProposalNotFoundException(id));
		if (!"PENDING".equals(row.status())) {
			throw new ConcurrentModificationException("이미 처리된 제안이다: " + id);
		}
		Set<UUID> ids = new LinkedHashSet<>(experienceIds);
		if (ids.contains(null) || ids.size() > MAX_EVIDENCE || (!ids.isEmpty()
			&& jdbc.sql("SELECT count(*) FROM memory.experience WHERE id IN (:ids)")
				.param("ids", ids).query(Long.class).single() != ids.size())) {
			throw new IllegalArgumentException("invalid evidence ids");
		}
		long existing = jdbc.sql("SELECT count(*) FROM memory.evidence WHERE proposal_id = ?")
			.param(id).query(Long.class).single();
		long overlap = ids.isEmpty() ? 0 : jdbc.sql("SELECT count(*) FROM memory.evidence WHERE proposal_id = :id AND experience_id IN (:ids)")
			.param("id", id).param("ids", ids).query(Long.class).single();
		if (existing + ids.size() - overlap > MAX_EVIDENCE) {
			throw new IllegalArgumentException("too many evidence ids");
		}
		for (UUID experience : ids) {
			jdbc.sql("INSERT INTO memory.evidence (proposal_id, experience_id) VALUES (?, ?) ON CONFLICT DO NOTHING")
				.param(id).param(experience).update();
		}
	}

	@Override
	@Transactional
	public ProposalView proposeAndApprove(MemoryDraft draft, List<UUID> experienceIds) {
		ProposalView p = propose(draft, experienceIds, true);
		decide(p.id(), p.version(), "APPROVE");
		return get(p.id());
	}

	@Override
	@Transactional
	public ProposalView create(MaintenanceRequest r) {
		if (r == null || r.action() == null || r.sources() == null || r.sources().size() != 1) {
			throw new IllegalArgumentException("action과 원본 기억 하나가 필요하다");
		}
		if (r.origin() == null || !ORIGINS.contains(r.origin())) {
			throw new IllegalArgumentException("origin은 ADMIN 또는 ANALYZER여야 한다");
		}
		if (r.reason() == null || r.reason().isBlank()) {
			throw new IllegalArgumentException("제안 사유가 필요하다");
		}
		Set<String> allowed = TARGET_STATUS.get(r.action());
		if (allowed == null) {
			throw new IllegalArgumentException("지원하지 않는 action: " + r.action());
		}
		List<MemoryDraft> outputs = r.outputs() == null ? List.of() : r.outputs();
		if (outputs.size() != (r.action().equals(EDIT) ? 1 : 0)) {
			throw new IllegalArgumentException(r.action() + "의 산출물 개수가 맞지 않는다");
		}
		SourceRef ref = r.sources().get(0);
		MemoryView source = jdbc.sql("SELECT * FROM memory.memory WHERE id = ? FOR UPDATE").param(ref.memoryId())
			.query((rs, n) -> new MemoryView(rs.getObject("id", UUID.class), rs.getString("title"),
				rs.getString("content"), rs.getString("scope"), rs.getString("scope_key"), rs.getString("status"),
				rs.getInt("version")))
			.optional().orElseThrow(() -> new IllegalArgumentException("기억을 찾을 수 없다: " + ref.memoryId()));
		if (source.version() != ref.version()) {
			throw new ConcurrentModificationException("원본 기억이 바뀌었다: " + source.id());
		}
		if (!allowed.contains(source.status())) {
			throw new IllegalArgumentException(r.action() + "을 할 수 없는 기억 상태다: " + source.status());
		}
		if (jdbc.sql("SELECT count(*) FROM memory.proposal WHERE status = 'PENDING' AND memory_id = ?")
			.param(source.id()).query(Integer.class).single() > 0) {
			throw new IllegalArgumentException("이미 검토 중인 제안이 있는 기억이다: " + source.id());
		}
		MemoryDraft draft = outputs.isEmpty()
			? new MemoryDraft(source.title(), source.content(), source.scope(), source.scopeKey())
			: memory.check(outputs.get(0));
		UUID id = insert(r.action(), source.id(), source.version(), "ADMIN".equals(r.origin()), draft,
			dev.junyoung.omnia.memory.internal.CredentialRedactor.redact(r.reason().strip()), r.experienceIds());
		return view(find(id).orElseThrow(), true);
	}

	@Override
	@Transactional
	public ProposalView createAndApprove(MaintenanceRequest r) {
		if (r == null || !"ADMIN".equals(r.origin())) {
			throw new IllegalArgumentException("즉시 승인은 사용자가 직접 쓴 제안(origin ADMIN)만 가능하다");
		}
		ProposalView created = create(r);
		decide(created.id(), created.version(), "APPROVE");
		return get(created.id());
	}

	@Override
	@Transactional
	public void decide(UUID id, int version, String action) {
		if (!"APPROVE".equals(action) && !"REJECT".equals(action)) {
			throw new IllegalArgumentException("action은 APPROVE 또는 REJECT여야 한다");
		}
		Row row = pendingRow(lockRow(id).orElseThrow(() -> new ProposalNotFoundException(id)), version);
		if (action.equals("APPROVE")) {
			apply(row);
		}
		jdbc.sql("UPDATE memory.proposal SET status = ?, updated_at = now(), decided_at = now() WHERE id = ?")
			.param(action.equals("APPROVE") ? "APPROVED" : "REJECTED").param(id).update();
	}

	@Override
	@Transactional
	public ProposalView revise(UUID id, int version, MemoryDraft draft) {
		return revise(id, version, draft, null);
	}

	@Override
	@Transactional
	public ProposalView revise(UUID id, int version, MemoryDraft draft, UUID agentId) {
		Row row = pendingRow(lockRow(id).orElseThrow(() -> new ProposalNotFoundException(id)), version);
		if (!hasDraft(row.action())) {
			throw new IllegalArgumentException("본문이 있는 제안만 수정할 수 있다");
		}
		if (agentId != null && !CREATE.equals(row.action())) {
			throw new IllegalArgumentException("에이전트는 신규 후보만 수정할 수 있다");
		}
		MemoryDraft d = memory.check(draft);
		jdbc.sql("""
			UPDATE memory.proposal SET title = :title, content = :content, scope = :scope, scope_key = :key,
			  version = version + 1, updated_at = now() WHERE id = :id""")
			.param("title", d.title()).param("content", d.content()).param("scope", d.scope())
			.param("key", d.scopeKey(), Types.VARCHAR).param("id", id).update();
		return view(find(id).orElseThrow(), true);
	}

	private static boolean hasDraft(String action) {
		return CREATE.equals(action) || EDIT.equals(action);
	}

	private UUID insert(String action, UUID memoryId, Integer baseVersion, boolean userAuthored, MemoryDraft d,
		String reason, List<UUID> experienceIds) {
		Set<UUID> experiences = new LinkedHashSet<>(experienceIds == null ? List.of() : experienceIds);
		if (experiences.size() > MAX_EVIDENCE || experiences.contains(null)) {
			throw new IllegalArgumentException("invalid evidence ids");
		}
		if (!experiences.isEmpty() && jdbc.sql("SELECT count(*) FROM memory.experience WHERE id IN (:ids)")
			.param("ids", experiences).query(Long.class).single() != experiences.size()) {
			throw new IllegalArgumentException("unknown evidence id");
		}
		UUID id = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO memory.proposal (id, action, memory_id, base_version, status, user_authored, title, content,
			  scope, scope_key, reason, version, created_at, updated_at)
			VALUES (:id, :action, :memoryId, :baseVersion, 'PENDING', :userAuthored, :title, :content,
			  :scope, :key, :reason, 1, now(), now())""")
			.param("id", id).param("action", action).param("memoryId", memoryId, Types.OTHER)
			.param("baseVersion", baseVersion, Types.INTEGER).param("userAuthored", userAuthored)
			.param("title", d.title()).param("content", d.content()).param("scope", d.scope())
			.param("key", d.scopeKey(), Types.VARCHAR).param("reason", reason).update();
		for (UUID e : experiences) {
			jdbc.sql("INSERT INTO memory.evidence (proposal_id, experience_id) VALUES (?, ?)").param(id).param(e).update();
		}
		return id;
	}

	private Optional<Row> find(UUID id) {
		return jdbc.sql("SELECT * FROM memory.proposal WHERE id = ?").param(id).query(ROW).optional();
	}

	private Optional<Row> lockRow(UUID id) {
		return jdbc.sql("SELECT * FROM memory.proposal WHERE id = ? FOR UPDATE").param(id).query(ROW).optional();
	}

	private Row pendingRow(Row row, int version) {
		if (!"PENDING".equals(row.status()) || row.version() != version) {
			throw new ConcurrentModificationException("이미 처리됐거나 바뀐 제안이다: " + row.id());
		}
		return row;
	}

	private ProposalView view(Row row, boolean withEvidence) {
		MemoryDraft d = row.draft();
		List<ExperienceView> evidence = withEvidence
			? jdbc.sql("""
				SELECT e.* FROM memory.experience e JOIN memory.evidence v ON v.experience_id = e.id
				WHERE v.proposal_id = ? ORDER BY e.created_at, e.id""").param(row.id()).query(EXPERIENCE).list()
			: List.of();
		return new ProposalView(row.id(), row.memoryId(), d.title(), d.content(), d.scope(), d.scopeKey(), row.status(), row.version(),
			row.reason(), before(row), row.action(), evidence);
	}

	private List<ProposalEvent> history(Row row) {
		List<ProposalEvent> events = new ArrayList<>();
		events.add(new ProposalEvent(1, "PROPOSED", row.userAuthored() ? "ADMIN" : "AGENT",
			row.reason().isBlank() ? null : row.reason(), row.createdAt()));
		if (row.decidedAt() != null) {
			events.add(new ProposalEvent(row.version(), row.status(), "ADMIN", null, row.decidedAt()));
		}
		// 결정과 적용 시각은 DB와 앱 시계가 달라 정렬하지 않고 이 순서로 붙인다.
		events.addAll(jdbc.sql("SELECT version, action, created_at FROM memory.revision WHERE proposal_id = ? ORDER BY version")
			.param(row.id()).query((rs, n) -> new ProposalEvent(rs.getInt("version"), "APPLIED", "SYSTEM",
				rs.getString("action"), rs.getObject("created_at", OffsetDateTime.class))).list());
		return events;
	}

	private Optional<MemoryDraft> beforeRevision(Row row) {
		if (row.baseVersion() == null) {
			return Optional.empty();
		}
		return jdbc.sql("SELECT title, content, scope, scope_key FROM memory.revision WHERE memory_id = ? AND version = ?")
			.param(row.memoryId()).param(row.baseVersion())
			.query((rs, n) -> new MemoryDraft(rs.getString("title"), rs.getString("content"), rs.getString("scope"),
				rs.getString("scope_key")))
			.optional();
	}

	/** 기준 version 당시의 기억 내용. 기억이 이후에 바뀌어도 제안이 본 원문을 그대로 보여 준다. */
	private String before(Row row) {
		return beforeRevision(row).map(d -> "[" + d.scope() + (d.scopeKey() == null ? "" : ":" + d.scopeKey()) + "] " + d.title()
			+ " (v" + row.baseVersion() + ", " + row.memoryId() + ")\n" + d.content()).orElse(null);
	}

	private void apply(Row row) {
		UUID memoryId = row.memoryId();
		int version;
		if (CREATE.equals(row.action())) {
			MemoryView created = memory.create(row.draft());
			jdbc.sql("UPDATE memory.proposal SET memory_id = ? WHERE id = ?").param(created.id()).param(row.id()).update();
			memoryId = created.id();
			version = created.version();
		} else {
			version = memory.change(memoryId, row.baseVersion(), row.action(), EDIT.equals(row.action()) ? row.draft() : null)
				.version();
		}
		jdbc.sql("UPDATE memory.revision SET proposal_id = ? WHERE memory_id = ? AND version = ?")
			.param(row.id()).param(memoryId).param(version).update();
	}
}
