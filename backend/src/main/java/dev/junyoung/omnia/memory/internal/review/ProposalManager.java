package dev.junyoung.omnia.memory.internal.review;

import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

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

/** 원본 검증과 적용을 한 트랜잭션에서 한다. 하나라도 실패하면 제안과 기억 모두 그대로 남는다. */
@Service
@RequiredArgsConstructor
class ProposalManager implements ProposalService, MaintenanceService {

	private static final Set<String> SCOPES = Set.of("GLOBAL", "PROJECT", "MACHINE", "TOOL");
	private static final Set<String> ORIGINS = Set.of("ADMIN", "ANALYZER");
	private static final String ADMIN = "ADMIN";
	private static final String CREATE = "CREATE";

	private static final RowMapper<ExperienceView> EXPERIENCE = (rs, n) -> new ExperienceView(
		rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("context"), rs.getString("observation"),
		rs.getString("feedback"), rs.getObject("project_id", UUID.class), rs.getObject("task_id", UUID.class),
		rs.getObject("agent_id", UUID.class));
	private static final RowMapper<MemoryDraft> DRAFT = (rs, n) -> new MemoryDraft(rs.getString("title"),
		rs.getString("content"), rs.getString("scope"), rs.getString("scope_key"));
	private static final RowMapper<Source> SOURCE = (rs, n) -> new Source(rs.getObject("id", UUID.class),
		rs.getInt("version"), rs.getString("title"), rs.getString("content"), rs.getString("scope"),
		rs.getString("scope_key"), rs.getString("status"));
	private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
		rs.getString("action"), rs.getString("status"), rs.getInt("version"), rs.getString("reason"),
		rs.getString("before_text"));

	private record Row(UUID id, String action, String status, int version, String reason, String before) {
	}

	private record Source(UUID id, int version, String title, String content, String scope, String scopeKey,
		String status) {
	}

	private final JdbcClient jdbc;
	private final MemoryService memory;

	@Override
	@Transactional(readOnly = true)
	public List<ProposalView> pending() {
		List<ProposalView> result = new ArrayList<>(memory.list().stream()
			.filter(m -> "CANDIDATE".equals(m.status())).map(m -> candidateView(m, List.of())).toList());
		jdbc.sql("SELECT * FROM memory.proposal WHERE status = 'PENDING' ORDER BY created_at, id")
			.query(ROW).list().forEach(row -> result.add(view(row, false)));
		return result;
	}

	@Override
	@Transactional(readOnly = true)
	public ProposalView get(UUID id) {
		return find(id).map(row -> view(row, true))
			.or(() -> candidate(id).map(m -> candidateView(m, memory.evidence(id))))
			.orElseThrow(() -> new ProposalNotFoundException(id));
	}

	@Override
	@Transactional(readOnly = true)
	public ProposalDetail detail(UUID id) {
		ProposalView view = get(id);
		Optional<Row> row = find(id);
		if (row.isEmpty()) {
			return new ProposalDetail(view, List.of(new MemoryDraft(view.title(), view.content(), view.scope(),
				view.scopeKey())), List.of(), history(id));
		}
		return new ProposalDetail(view, outputs(id), refs(id), history(id));
	}

	@Override
	@Transactional
	public ProposalView create(MaintenanceRequest r) {
		if (r == null || r.action() == null || r.sources() == null || r.sources().isEmpty()) {
			throw new IllegalArgumentException("action과 원본 기억이 필요하다");
		}
		if (r.origin() == null || !ORIGINS.contains(r.origin())) {
			throw new IllegalArgumentException("origin은 ADMIN 또는 ANALYZER여야 한다");
		}
		if (r.reason() == null || r.reason().isBlank()) {
			throw new IllegalArgumentException("제안 사유가 필요하다");
		}
		List<MemoryDraft> outputs = r.outputs() == null ? List.of() : r.outputs();
		int s = r.sources().size(), o = outputs.size();
		boolean shape = switch (r.action()) {
			case "EDIT", "SCOPE" -> s == 1 && o == 1;
			case "MERGE" -> s >= 2 && o == 1;
			case "SPLIT" -> s == 1 && o >= 2;
			case "SUSPEND", "ARCHIVE" -> o == 0;
			default -> throw new IllegalArgumentException("지원하지 않는 action: " + r.action());
		};
		if (!shape) {
			throw new IllegalArgumentException(r.action() + "의 원본·산출물 개수가 맞지 않는다");
		}
		if (r.sources().stream().map(SourceRef::memoryId).distinct().count() != s) {
			throw new IllegalArgumentException("같은 기억을 중복해서 담을 수 없다");
		}
		List<Source> sources = lock(r.sources());
		Source first = sources.get(0);
		if (sources.stream().anyMatch(x -> !Objects.equals(x.scope(), first.scope())
			|| !Objects.equals(x.scopeKey(), first.scopeKey()))) {
			throw new IllegalArgumentException("원본은 모두 같은 범위여야 한다");
		}
		checkOutputs(r.action(), first, outputs);
		for (Source x : sources) {
			if (jdbc.sql("""
				SELECT count(*) FROM memory.proposal_source s JOIN memory.proposal p ON p.id = s.proposal_id
				WHERE p.status = 'PENDING' AND s.memory_id = ?""").param(x.id()).query(Integer.class).single() > 0) {
				throw new IllegalArgumentException("이미 검토 중인 제안이 있는 기억이다: " + x.id());
			}
		}
		Set<UUID> experiences = new LinkedHashSet<>(r.experienceIds() == null ? List.of() : r.experienceIds());
		for (UUID e : experiences) {
			if (jdbc.sql("SELECT count(*) FROM memory.experience WHERE id = ?").param(e)
				.query(Integer.class).single() == 0) {
				throw new IllegalArgumentException("경험을 찾을 수 없다: " + e);
			}
		}

		UUID id = UUID.randomUUID();
		String before = sources.stream().map(x -> "[" + x.scope() + (x.scopeKey() == null ? "" : ":" + x.scopeKey())
			+ "] " + x.title() + " (v" + x.version() + ", " + x.id() + ")\n" + x.content())
			.collect(Collectors.joining("\n\n---\n\n"));
		jdbc.sql("""
			INSERT INTO memory.proposal (id, action, origin, status, version, reason, before_text, created_at, updated_at)
			VALUES (?, ?, ?, 'PENDING', 1, ?, ?, now(), now())""")
			.param(id).param(r.action()).param(r.origin()).param(r.reason().strip()).param(before).update();
		for (Source x : sources) {
			jdbc.sql("INSERT INTO memory.proposal_source (proposal_id, memory_id, memory_version) VALUES (?, ?, ?)")
				.param(id).param(x.id()).param(x.version()).update();
		}
		for (int i = 0; i < o; i++) {
			MemoryDraft d = outputs.get(i);
			jdbc.sql("""
				INSERT INTO memory.proposal_output (proposal_id, position, title, content, scope, scope_key)
				VALUES (:id, :pos, :title, :content, :scope, :key)""")
				.param("id", id).param("pos", i).param("title", d.title().strip()).param("content", d.content().strip())
				.param("scope", d.scope()).param("key", d.scopeKey(), Types.VARCHAR).update();
		}
		for (UUID e : experiences) {
			jdbc.sql("INSERT INTO memory.proposal_evidence (proposal_id, experience_id) VALUES (?, ?)")
				.param(id).param(e).update();
		}
		event(id, 1, "CREATED", r.origin(), null);
		return view(find(id).orElseThrow(), true);
	}

	@Override
	@Transactional
	public void decide(UUID id, int version, String action) {
		if (!"APPROVE".equals(action) && !"REJECT".equals(action)) {
			throw new IllegalArgumentException("action은 APPROVE 또는 REJECT여야 한다");
		}
		Optional<Row> found = lockRow(id);
		if (found.isEmpty()) {
			MemoryView m = memory.change(id, version, action, null);
			event(id, m.version(), action.equals("APPROVE") ? "APPROVED" : "REJECTED", ADMIN, null);
			return;
		}
		Row row = pendingRow(found.get(), version);
		String note = null;
		if (action.equals("APPROVE")) {
			note = apply(row);
		}
		jdbc.sql("UPDATE memory.proposal SET status = ?, updated_at = now(), decided_at = now() WHERE id = ?")
			.param(action.equals("APPROVE") ? "APPROVED" : "REJECTED").param(id).update();
		event(id, row.version(), action.equals("APPROVE") ? "APPROVED" : "REJECTED", ADMIN, note);
	}

	@Override
	@Transactional
	public ProposalView revise(UUID id, int version, MemoryDraft draft) {
		return revise(id, version, draft, null);
	}

	@Override
	@Transactional
	public ProposalView revise(UUID id, int version, MemoryDraft draft, UUID agentId) {
		Optional<Row> found = lockRow(id);
		if (found.isEmpty()) {
			MemoryView m = candidate(id).orElseThrow(() -> new ProposalNotFoundException(id));
			if (m.version() != version) {
				throw new ConcurrentModificationException("이미 바뀐 제안이다: " + id);
			}
			MemoryView edited = memory.change(id, version, "EDIT", draft);
			event(id, edited.version(), "REVISED", agentId == null ? ADMIN : "AGENT:" + agentId, null);
			return candidateView(edited, memory.evidence(id));
		}
		if (agentId != null)
			throw new IllegalArgumentException("에이전트는 신규 후보만 수정할 수 있다");
		Row row = pendingRow(found.get(), version);
		List<MemoryDraft> outputs = outputs(id);
		if (outputs.size() != 1) {
			throw new IllegalArgumentException("산출물이 하나인 제안만 수정할 수 있다");
		}
		checkOutputs(row.action(), sourcesOf(id).get(0), List.of(draft));
		jdbc.sql("""
			UPDATE memory.proposal_output SET title = :title, content = :content, scope = :scope, scope_key = :key
			WHERE proposal_id = :id AND position = 0""")
			.param("title", draft.title().strip()).param("content", draft.content().strip()).param("scope", draft.scope())
			.param("key", draft.scopeKey(), Types.VARCHAR).param("id", id).update();
		jdbc.sql("UPDATE memory.proposal SET version = version + 1, updated_at = now() WHERE id = ?").param(id).update();
		event(id, row.version() + 1, "REVISED", ADMIN, null);
		return view(find(id).orElseThrow(), true);
	}

	@Override
	@Transactional
	public ProposalView recordIntent(UUID id, int version, String action, UUID agentId) {
		if (agentId == null || (!"APPROVE".equals(action) && !"REJECT".equals(action))) {
			throw new IllegalArgumentException("agentId와 APPROVE 또는 REJECT가 필요하다");
		}
		ProposalView view = get(id);
		if (view.version() != version || !(view.status().equals("PENDING") || view.status().equals("CANDIDATE"))) {
			throw new ConcurrentModificationException("이미 바뀐 제안이다: " + id);
		}
		event(id, version, "INTENT_" + action, "AGENT:" + agentId, null);
		return view;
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

	private Optional<MemoryView> candidate(UUID id) {
		return memory.list().stream().filter(m -> m.id().equals(id) && "CANDIDATE".equals(m.status())).findFirst();
	}

	private ProposalView candidateView(MemoryView m, List<ExperienceView> evidence) {
		return new ProposalView(m.id(), m.title(), m.content(), m.scope(), m.scopeKey(), m.status(), m.version(), "",
			null, CREATE, evidence);
	}

	private ProposalView view(Row row, boolean withEvidence) {
		List<MemoryDraft> outputs = outputs(row.id());
		List<Source> sources = sourcesOf(row.id());
		String title, content;
		MemoryDraft first = outputs.isEmpty() ? null : outputs.get(0);
		if (first == null) {
			title = sources.stream().map(Source::title).collect(Collectors.joining(", "));
			content = "";
		} else if (outputs.size() == 1) {
			title = first.title();
			content = first.content();
		} else {
			title = first.title() + " 외 " + (outputs.size() - 1) + "건";
			content = outputs.stream().map(d -> "## " + d.title() + "\n" + d.content())
				.collect(Collectors.joining("\n\n"));
		}
		String scope = first != null ? first.scope() : sources.get(0).scope();
		String key = first != null ? first.scopeKey() : sources.get(0).scopeKey();
		List<ExperienceView> evidence = withEvidence ? evidence(row.id()) : List.of();
		return new ProposalView(row.id(), title, content, scope, key, row.status(), row.version(), row.reason(),
			row.before(), row.action(), evidence);
	}

	private List<MemoryDraft> outputs(UUID id) {
		return jdbc.sql("SELECT title, content, scope, scope_key FROM memory.proposal_output WHERE proposal_id = ? ORDER BY position")
			.param(id).query(DRAFT).list();
	}

	private List<SourceRef> refs(UUID id) {
		return jdbc.sql("SELECT memory_id, memory_version FROM memory.proposal_source WHERE proposal_id = ? ORDER BY memory_id")
			.param(id).query((rs, n) -> new SourceRef(rs.getObject("memory_id", UUID.class), rs.getInt("memory_version")))
			.list();
	}

	private List<Source> sourcesOf(UUID id) {
		return jdbc.sql("""
			SELECT m.id, m.version, m.title, m.content, m.scope, m.scope_key, m.status
			FROM memory.proposal_source s JOIN memory.memory m ON m.id = s.memory_id
			WHERE s.proposal_id = ? ORDER BY m.id""").param(id).query(SOURCE).list();
	}

	private List<ExperienceView> evidence(UUID id) {
		return jdbc.sql(EVIDENCE_SQL).param("id", id).query(EXPERIENCE).list();
	}

	// 제안이 직접 단 경험과 원본 기억의 근거를 합친다.
	private static final String EVIDENCE_SQL = """
		SELECT e.* FROM memory.experience e WHERE e.id IN (
			SELECT experience_id FROM memory.proposal_evidence WHERE proposal_id = :id
			UNION
			SELECT ev.experience_id FROM memory.evidence ev
			JOIN memory.proposal_source s ON s.memory_id = ev.memory_id WHERE s.proposal_id = :id)
		ORDER BY e.created_at, e.id""";

	private List<ProposalEvent> history(UUID id) {
		return jdbc.sql("SELECT version, event, actor, note, created_at FROM memory.proposal_history WHERE target_id = ? ORDER BY id")
			.param(id).query((rs, n) -> new ProposalEvent(rs.getInt("version"), rs.getString("event"),
				rs.getString("actor"), rs.getString("note"), rs.getObject("created_at", java.time.OffsetDateTime.class)))
			.list();
	}

	private void event(UUID target, int version, String event, String actor, String note) {
		jdbc.sql("""
			INSERT INTO memory.proposal_history (target_id, version, event, actor, note, created_at)
			VALUES (:target, :version, :event, :actor, :note, clock_timestamp())""")
			.param("target", target).param("version", version).param("event", event)
			.param("actor", actor).param("note", note, Types.VARCHAR).update();
	}

	/** 원본 행을 id 순으로 잠그고 제안 당시 버전과 같은 ACTIVE 상태인지 확인한다. */
	private List<Source> lock(List<SourceRef> refs) {
		List<Source> locked = new ArrayList<>();
		for (SourceRef ref : refs.stream().sorted(Comparator.comparing(SourceRef::memoryId)).toList()) {
			Source s = jdbc.sql("""
				SELECT id, version, title, content, scope, scope_key, status FROM memory.memory WHERE id = ? FOR UPDATE""")
				.param(ref.memoryId()).query(SOURCE).optional()
				.orElseThrow(() -> new IllegalArgumentException("기억을 찾을 수 없다: " + ref.memoryId()));
			if (s.version() != ref.version()) {
				throw new ConcurrentModificationException("원본 기억이 바뀌었다: " + s.id());
			}
			if (!"ACTIVE".equals(s.status())) {
				throw new IllegalArgumentException("ACTIVE 기억만 원본으로 쓸 수 있다: " + s.id());
			}
			locked.add(s);
		}
		return locked;
	}

	/** 범위 변경(SCOPE)이 아니면 산출물이 원본 범위를 벗어날 수 없다. */
	private void checkOutputs(String action, Source source, List<MemoryDraft> outputs) {
		for (MemoryDraft d : outputs) {
			if (d == null || d.title() == null || d.title().isBlank() || d.content() == null || d.content().isBlank()) {
				throw new IllegalArgumentException("산출물의 제목과 내용이 필요하다");
			}
			if (d.scope() == null || !SCOPES.contains(d.scope()) || ("GLOBAL".equals(d.scope()) != (d.scopeKey() == null))
				|| (d.scopeKey() != null && d.scopeKey().isBlank())) {
				throw new IllegalArgumentException("범위가 올바르지 않다");
			}
			if (Set.of("PROJECT", "MACHINE").contains(d.scope())) {
				UUID.fromString(d.scopeKey());
			}
			boolean same = d.scope().equals(source.scope()) && Objects.equals(d.scopeKey(), source.scopeKey());
			if (action.equals("SCOPE") == same) {
				throw new IllegalArgumentException(same ? "범위를 바꾸지 않는 제안에는 SCOPE를 쓸 수 없다"
					: "범위 변경은 SCOPE 제안으로만 할 수 있다");
			}
		}
	}

	private String apply(Row row) {
		List<SourceRef> refs = refs(row.id());
		List<Source> sources = lock(refs);
		List<MemoryDraft> outputs = outputs(row.id());
		List<UUID> resulting = new ArrayList<>();
		switch (row.action()) {
			case "EDIT", "SCOPE" -> {
				Source s = sources.get(0);
				MemoryView edited = memory.change(s.id(), s.version(), "EDIT", outputs.get(0));
				memory.change(edited.id(), edited.version(), "APPROVE", null);
				resulting.add(s.id());
			}
			case "MERGE", "SPLIT" -> {
				List<UUID> evidence = jdbc.sql(EVIDENCE_SQL).param("id", row.id()).query(EXPERIENCE).list().stream()
					.map(ExperienceView::id).toList();
				for (MemoryDraft d : outputs) {
					MemoryView created = memory.propose(d, evidence);
					resulting.add(memory.change(created.id(), created.version(), "APPROVE", null).id());
				}
				for (Source s : sources) {
					memory.change(s.id(), s.version(), "ARCHIVE", null);
				}
			}
			default -> sources.forEach(s -> memory.change(s.id(), s.version(), row.action(), null));
		}
		for (int i = 0; i < resulting.size(); i++) {
			jdbc.sql("UPDATE memory.proposal_output SET memory_id = ? WHERE proposal_id = ? AND position = ?")
				.param(resulting.get(i)).param(row.id()).param(i).update();
		}
		return resulting.isEmpty() ? null : resulting.stream().map(UUID::toString).collect(Collectors.joining(","));
	}
}
