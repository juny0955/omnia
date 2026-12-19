package dev.junyoung.omnia.memory.internal.learning;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.LearningFinding;
import dev.junyoung.omnia.memory.learning.LearningInput;
import dev.junyoung.omnia.memory.learning.LearningModel;
import dev.junyoung.omnia.memory.learning.LearningReport;
import dev.junyoung.omnia.memory.learning.LearningTrace;
import dev.junyoung.omnia.memory.learning.MemoryLearning;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class LearningService implements MemoryLearning {

	private static final int FRESH_LIMIT = 50;
	private static final int PENDING_LIMIT = 100;
	private static final int RULE_LIMIT = 40;
	private static final int FIELD_LIMIT = 500;
	private static final String EXPERIENCE = """
		SELECT e.id, e.type, e.context, e.observation, e.feedback, e.project_id, e.task_id, e.agent_id
		FROM memory.experience e""";
	private static final RowMapper<ExperienceView> EXPERIENCE_ROW = (rs, i) -> new ExperienceView(
		rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("context"), rs.getString("observation"),
		rs.getString("feedback"), rs.getObject("project_id", UUID.class), rs.getObject("task_id", UUID.class),
		rs.getObject("agent_id", UUID.class));

	private final JdbcClient jdbc;
	private final MemoryService memories;
	private final TransactionTemplate tx;
	// shortcut: 서버 한 대 기준의 중복 실행 방지, 다중 인스턴스가 되면 DB 잠금으로 바꾼다.
	private final AtomicBoolean running = new AtomicBoolean();

	@Override
	public LearningReport analyze(LearningModel model) {
		if (!running.compareAndSet(false, true))
			return LearningReport.EMPTY;
		try {
			return run(model);
		} finally {
			running.set(false);
		}
	}

	private LearningReport run(LearningModel model) {
		List<ExperienceView> fresh = jdbc.sql(EXPERIENCE + """
				 LEFT JOIN memory.learning_experience l ON l.experience_id = e.id
				WHERE l.experience_id IS NULL AND e.project_id IS NOT DISTINCT FROM (
				    SELECT x.project_id FROM memory.experience x
				    WHERE NOT EXISTS (SELECT 1 FROM memory.learning_experience h WHERE h.experience_id = x.id)
				    ORDER BY x.created_at, x.id LIMIT 1)
				ORDER BY e.created_at, e.id LIMIT :n""").param("n", FRESH_LIMIT).query(EXPERIENCE_ROW).list();
		int duplicates = 0;
		List<UUID> counted = new ArrayList<>();
		for (ExperienceView e : fresh) {
			Optional<String> status = register(e);
			if (status.isEmpty())
				continue;
			if (status.get().equals("DUPLICATE"))
				duplicates++;
			else
				counted.add(e.id());
		}
		if (counted.isEmpty())
			return new LearningReport(fresh.size(), duplicates, 0, 0, 0, 0, 0);

		List<ExperienceView> pending = jdbc.sql(EXPERIENCE + """
				 JOIN memory.learning_experience l ON l.experience_id = e.id
				WHERE l.status = 'COUNTED' AND l.resolution IS NULL
				AND e.project_id IS NOT DISTINCT FROM CAST(:project AS uuid)
				ORDER BY l.created_at DESC, e.id LIMIT :n""")
			.param("project", fresh.getFirst().projectId()).param("n", PENDING_LIMIT).query(EXPERIENCE_ROW).list();
		List<MemoryView> all = memories.list();
		List<MemoryView> shown = relevantRules(all, pending);
		LearningDecision decision;
		try {
			decision = model.decide(input(pending, shown));
		} catch (Exception e) {
			// 모델 호출 실패 후에도 다음 실행에서 미처리 경험을 다시 읽는다.
			jdbc.sql("DELETE FROM memory.learning_experience WHERE experience_id IN (:ids) AND resolution IS NULL")
				.param("ids", counted).update();
			throw new IllegalStateException("학습 분석 호출에 실패했다", e);
		}
		Tally tally = new Tally();
		List<LearningDecision.Finding> suggested = decision == null ? List.of() : decision.findings();
		List<LearningDecision.Finding> valid = LearningPolicy.validate(new LearningDecision(suggested), pending.size(), shown.size());
		if (valid.size() < suggested.size())
			log.warn("학습 제안 {}건 중 {}건을 검증에서 버렸다", suggested.size(), suggested.size() - valid.size());
		for (LearningDecision.Finding f : valid) {
			try {
				apply(f, pending, shown, all, tally);
			} catch (RuntimeException e) {
				log.warn("학습 제안을 적용하지 못했다: action={}", f.action(), e);
			}
		}
		return new LearningReport(fresh.size(), duplicates, tally.proposed, tally.attached, tally.findings,
			tally.suppressed, tally.deferred);
	}

	/** 처음 본 경험을 등록한다. 같은 내용이 이미 근거로 세어졌으면 DUPLICATE이고, 동시에 등록되어 졌으면 비어 있다. */
	private Optional<String> register(ExperienceView e) {
		return jdbc.sql("""
				INSERT INTO memory.learning_experience (experience_id, dedup_key, task_key, status)
				SELECT :id, :key, :task, CASE WHEN EXISTS (
				    SELECT 1 FROM memory.learning_experience WHERE dedup_key = :key AND status = 'COUNTED')
				    THEN 'DUPLICATE' ELSE 'COUNTED' END
				ON CONFLICT DO NOTHING RETURNING status""")
			.param("id", e.id()).param("key", LearningPolicy.dedupKey(e)).param("task", LearningPolicy.taskKey(e))
			.query(String.class).optional();
	}

	private static List<MemoryView> relevantRules(List<MemoryView> all, List<ExperienceView> pending) {
		Set<String> projects = pending.stream().map(ExperienceView::projectId).filter(Objects::nonNull)
			.map(UUID::toString).collect(Collectors.toSet());
		return all.stream().filter(r -> r.scope().equals("GLOBAL") || r.scope().equals("PROJECT") && projects.contains(r.scopeKey()))
			.limit(RULE_LIMIT).toList();
	}

	private static LearningInput input(List<ExperienceView> pending, List<MemoryView> rules) {
		List<LearningInput.Experience> experiences = new ArrayList<>();
		for (int i = 0; i < pending.size(); i++) {
			ExperienceView e = pending.get(i);
			experiences.add(new LearningInput.Experience(i, e.type(), cut(e.context()), cut(e.observation()), cut(e.feedback())));
		}
		List<LearningInput.Rule> shown = new ArrayList<>();
		for (int i = 0; i < rules.size(); i++) {
			MemoryView r = rules.get(i);
			shown.add(new LearningInput.Rule(i, cut(r.title()), cut(r.content()), r.scope(), r.status()));
		}
		return new LearningInput(experiences, shown);
	}

	private static String cut(String text) {
		return text == null || text.length() <= FIELD_LIMIT ? text : text.substring(0, FIELD_LIMIT);
	}

	private void apply(LearningDecision.Finding f, List<ExperienceView> pending, List<MemoryView> shown,
		List<MemoryView> all, Tally tally) {
		List<ExperienceView> evidence = f.experiences().stream().map(pending::get).toList();
		List<UUID> ids = evidence.stream().map(ExperienceView::id).toList();
		String basis = f.explicit() && evidence.stream().anyMatch(e -> "PREFERENCE".equals(e.type())) ? "EXPLICIT" : "INFERRED";
		if (!f.action().equals("NEW")) {
			applyToRule(f.action(), shown.get(f.rule()), ids, f.reason(), basis, tally);
			return;
		}
		LearningPolicy.Scope scope = LearningPolicy.scope(evidence);
		Optional<MemoryView> same = LearningPolicy.findSame(all, scope, f.content());
		if (same.isPresent()) {
			applyToRule("SUPPORT", same.get(), ids, f.reason(), basis, tally);
			return;
		}
		if (!LearningPolicy.ready(evidence, f.explicit())) {
			tally.deferred += ids.size();
			return;
		}
		tx.executeWithoutResult(status -> {
			MemoryView proposed = memories.propose(new MemoryDraft(f.title(), f.content(), scope.scope(), scope.key()), ids);
			resolve(ids, "PROPOSED", basis, proposed.id(), null);
		});
		tally.proposed++;
	}

	private void applyToRule(String kind, MemoryView rule, List<UUID> ids, String reason, String basis, Tally tally) {
		if (LearningPolicy.suppressed(rule)) {
			resolve(ids, "SUPPRESSED", basis, rule.id(), null);
			tally.suppressed += ids.size();
		} else if (kind.equals("SUPPORT") && rule.status().equals("CANDIDATE")) {
			tx.executeWithoutResult(status -> {
				ids.forEach(id -> jdbc.sql("""
						INSERT INTO memory.evidence (memory_id, experience_id)
						SELECT :memoryId, :id WHERE NOT EXISTS (
						    SELECT 1 FROM memory.evidence WHERE memory_id = :memoryId AND experience_id = :id)""")
					.param("memoryId", rule.id()).param("id", id).update());
				resolve(ids, "ATTACHED", basis, rule.id(), null);
			});
			tally.attached += ids.size();
		} else {
			UUID findingId = UUID.randomUUID();
			tx.executeWithoutResult(status -> {
				jdbc.sql("INSERT INTO memory.learning_finding (id, kind, memory_id, reason) VALUES (:id, :kind, :memoryId, :reason)")
					.param("id", findingId).param("kind", kind).param("memoryId", rule.id()).param("reason", reason).update();
				resolve(ids, "FINDING", basis, rule.id(), findingId);
			});
			tally.findings++;
		}
	}

	private void resolve(List<UUID> ids, String resolution, String basis, UUID memoryId, UUID findingId) {
		jdbc.sql("""
				UPDATE memory.learning_experience SET resolution = :resolution, basis = :basis, memory_id = :memoryId,
				       finding_id = :findingId
				WHERE experience_id IN (:ids) AND resolution IS NULL""")
			.param("resolution", resolution).param("basis", basis).param("memoryId", memoryId)
			.param("findingId", findingId).param("ids", ids).update();
	}

	@Override
	public List<LearningFinding> findings() {
		Map<UUID, List<UUID>> evidence = new LinkedHashMap<>();
		jdbc.sql("SELECT finding_id, experience_id FROM memory.learning_experience WHERE finding_id IS NOT NULL ORDER BY created_at, experience_id")
			.query((rs, i) -> Map.entry(rs.getObject("finding_id", UUID.class), rs.getObject("experience_id", UUID.class)))
			.list().forEach(e -> evidence.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue()));
		return jdbc.sql("SELECT id, kind, memory_id, reason, created_at FROM memory.learning_finding WHERE status = 'OPEN' ORDER BY created_at DESC, id")
			.query((rs, i) -> {
				UUID id = rs.getObject("id", UUID.class);
				return new LearningFinding(id, rs.getString("kind"), rs.getObject("memory_id", UUID.class),
					rs.getString("reason"), evidence.getOrDefault(id, List.of()), rs.getObject("created_at", OffsetDateTime.class));
			}).list();
	}

	@Override
	public void dismiss(UUID findingId) {
		int updated = jdbc.sql("UPDATE memory.learning_finding SET status = 'DISMISSED' WHERE id = :id")
			.param("id", findingId).update();
		if (updated == 0)
			throw new IllegalArgumentException("검토 신호를 찾을 수 없다: " + findingId);
	}

	@Override
	public List<LearningTrace> traces(UUID memoryId) {
		return jdbc.sql("""
				SELECT experience_id, resolution, basis FROM memory.learning_experience
				WHERE memory_id = :id AND resolution IS NOT NULL ORDER BY created_at, experience_id""")
			.param("id", memoryId)
			.query((rs, i) -> new LearningTrace(rs.getObject("experience_id", UUID.class), rs.getString("resolution"),
				rs.getString("basis")))
			.list();
	}

	private static final class Tally {
		int proposed;
		int attached;
		int findings;
		int suppressed;
		int deferred;
	}
}
