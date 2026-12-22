package dev.junyoung.omnia.memory.internal.learning;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MaintenanceRequest;
import dev.junyoung.omnia.memory.MaintenanceService;
import dev.junyoung.omnia.memory.MemoryDraft;
import dev.junyoung.omnia.memory.MemoryService;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.ProposalService;
import dev.junyoung.omnia.memory.ProposalView;
import dev.junyoung.omnia.memory.SourceRef;
import dev.junyoung.omnia.memory.internal.CredentialRedactor;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.memory.learning.LearningInput;
import dev.junyoung.omnia.memory.learning.LearningModel;
import dev.junyoung.omnia.memory.learning.LearningReport;
import dev.junyoung.omnia.memory.learning.MemoryLearning;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class LearningService implements MemoryLearning {
	private final JdbcClient jdbc;
	private final MemoryService memories;
	private final ProposalService proposals;
	private final MaintenanceService maintenance;
	private final TransactionTemplate tx;

	@Override
	public LearningReport analyze(LearningModel model) {
		return tx.execute(status -> run(model));
	}

	private LearningReport run(LearningModel model) {
		List<ExperienceView> rows = jdbc.sql("""
			SELECT * FROM memory.experience WHERE status IN ('PENDING', 'FAILED', 'DEFERRED')
			ORDER BY CASE WHEN status = 'DEFERRED' THEN 1 ELSE 0 END, created_at, id LIMIT 50 FOR UPDATE SKIP LOCKED
			""").query((rs, n) -> new ExperienceView(rs.getObject("id", UUID.class), rs.getString("type"),
				rs.getString("context"), rs.getString("observation"), rs.getString("feedback"),
				rs.getObject("project_id", UUID.class), rs.getObject("task_id", UUID.class),
				rs.getObject("agent_id", UUID.class))).list();
		if (rows.isEmpty()) return LearningReport.EMPTY;
		UUID project = rows.getFirst().projectId();
		rows = rows.stream().filter(e -> Objects.equals(e.projectId(), project)).toList();
		Set<UUID> linked = new HashSet<>(jdbc.sql("SELECT DISTINCT experience_id FROM memory.evidence")
			.query(UUID.class).list());
		List<ExperienceView> processed = jdbc.sql("""
			SELECT * FROM memory.experience e WHERE status = 'DONE' OR EXISTS (SELECT 1 FROM memory.evidence v WHERE v.experience_id = e.id)
			""").query((rs, n) -> new ExperienceView(rs.getObject("id", UUID.class), rs.getString("type"),
				rs.getString("context"), rs.getString("observation"), rs.getString("feedback"),
				rs.getObject("project_id", UUID.class), rs.getObject("task_id", UUID.class),
				rs.getObject("agent_id", UUID.class))).list();
		Set<List<Object>> seen = new HashSet<>();
		processed.forEach(e -> seen.add(key(e)));
		List<ExperienceView> pending = new ArrayList<>();
		int duplicates = 0;
		for (ExperienceView e : rows) {
			if (linked.contains(e.id())) {
				mark(List.of(e.id()), "EXCLUDED", "이미 제안의 근거로 연결된 경험");
				duplicates++;
			} else if (!seen.add(key(e))) {
				mark(List.of(e.id()), "EXCLUDED", "이미 처리했거나 같은 배치의 중복 경험");
				duplicates++;
			} else pending.add(e);
		}
		if (pending.isEmpty()) return new LearningReport(rows.size(), duplicates, 0, 0, 0, 0, 0);
		List<MemoryView> rules = memories.list().stream().filter(r -> r.scope().equals("GLOBAL")
			|| r.scope().equals("PROJECT") && Objects.equals(r.scopeKey(), Objects.toString(project, null))).limit(40).toList();
		List<ProposalView> candidates = new ArrayList<>(proposals.pending().stream()
			.filter(p -> p.scope().equals("GLOBAL") || p.scope().equals("PROJECT")
				&& Objects.equals(p.scopeKey(), Objects.toString(project, null))).toList());
		List<LearningInput.Rule> shown = new ArrayList<>();
		for (MemoryView r : rules) shown.add(new LearningInput.Rule(shown.size(), cut(r.title()), cut(r.content()), r.scope(), r.status()));
		for (ProposalView p : candidates) shown.add(new LearningInput.Rule(shown.size(), cut(p.title()), cut(p.content()), p.scope(), "PENDING"));
		List<LearningInput.Experience> input = new ArrayList<>();
		for (ExperienceView e : pending) input.add(new LearningInput.Experience(input.size(), e.type(), cut(e.context()), cut(e.observation()), cut(e.feedback())));
		LearningDecision decision;
		try {
			decision = model.decide(new LearningInput(input, shown));
			validate(decision, pending.size(), shown.size());
		} catch (Exception e) {
			mark(pending.stream().map(ExperienceView::id).toList(), "FAILED", "모델 호출 또는 출력 검증 실패");
			return new LearningReport(rows.size(), duplicates, 0, 0, 0, 0, 0);
		}
		int created = 0, attached = 0, findings = 0, deferred = 0;
		Set<Integer> used = new HashSet<>();
		for (LearningDecision.Finding f : decision.findings()) {
			used.addAll(f.experiences());
			List<ExperienceView> evidence = f.experiences().stream().map(pending::get).toList();
			List<UUID> ids = evidence.stream().map(ExperienceView::id).toList();
			UUID target = null;
			if (f.action().equals("SUPPORT") && f.rule() >= rules.size()) target = candidates.get(f.rule() - rules.size()).id();
			if (f.action().equals("NEW")) {
				String scope = project == null ? "GLOBAL" : "PROJECT";
				String key = Objects.toString(project, null);
				target = candidates.stream().filter(p -> p.action().equals("CREATE") && p.scope().equals(scope) && Objects.equals(p.scopeKey(), key)
					&& norm(p.content()).equals(norm(f.content()))).map(ProposalView::id).findFirst().orElse(null);
				if (target == null && rules.stream().anyMatch(r -> r.scope().equals(scope)
					&& Objects.equals(r.scopeKey(), key) && norm(r.content()).equals(norm(f.content())))) {
					mark(ids, "DEFERRED", "같은 기존 규칙이 있어 검토가 필요함");
					deferred += ids.size();
					continue;
				}
				if (target == null) {
					if (!ready(evidence, f.explicit())) {
						mark(ids, "DEFERRED", "독립 작업의 근거가 부족함");
						deferred += ids.size();
						continue;
					}
					candidates.add(proposals.propose(new MemoryDraft(f.title(), f.content(), scope, key), ids, false));
					created++;
				}
			} else if (f.rule() < rules.size() && (f.action().equals("CONFLICT") || f.action().equals("EXCEPTION"))) {
				MemoryView rule = rules.get(f.rule());
				String action = f.action().equals("EXCEPTION") && f.content() != null && !f.content().isBlank() ? "EDIT" : "SUSPEND";
				List<MemoryDraft> outputs = action.equals("EDIT") ? List.of(new MemoryDraft(
					f.title() == null || f.title().isBlank() ? rule.title() : f.title(), f.content(), rule.scope(), rule.scopeKey())) : List.of();
				maintenance.create(new MaintenanceRequest(action, "ANALYZER", f.reason().isBlank() ? "경험과 기존 규칙의 충돌" : f.reason(),
					List.of(new SourceRef(rule.id(), rule.version())), outputs, ids));
				findings++;
			} else if (target == null) {
				mark(ids, "DEFERRED", "기존 규칙의 검토가 필요함");
				deferred += ids.size();
				continue;
			}
			if (target != null) {
				proposals.attachEvidence(target, ids);
				attached += ids.size();
			}
			mark(ids, "DONE", null);
		}
		List<UUID> unused = new ArrayList<>();
		for (int i = 0; i < pending.size(); i++) if (!used.contains(i)) unused.add(pending.get(i).id());
		if (!unused.isEmpty()) mark(unused, "DEFERRED", "모델이 규칙 후보를 찾지 못함");
		return new LearningReport(rows.size(), duplicates, created, attached, findings, 0, deferred + unused.size());
	}

	private void mark(List<UUID> ids, String status, String reason) {
		jdbc.sql("UPDATE memory.experience SET status = :status, reason = :reason WHERE id IN (:ids)")
			.param("status", status).param("reason", reason).param("ids", ids).update();
	}

	private static List<Object> key(ExperienceView e) {
		return List.of(e.type(), Objects.toString(e.projectId(), ""), Objects.toString(e.taskId(), Objects.toString(e.agentId(), "")),
			norm(e.observation()), norm(e.feedback()));
	}
	private static String norm(String s) { return s == null ? "" : s.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT); }
	private static String cut(String s) { return s == null || s.length() <= 500 ? s : s.substring(0, 500); }
	private static boolean ready(List<ExperienceView> e, boolean explicit) {
		return explicit && e.stream().anyMatch(x -> x.type().equals("PREFERENCE"))
			|| e.stream().filter(x -> x.type().equals("CORRECTION") && x.taskId() != null).map(ExperienceView::taskId).distinct().count() >= 2
			|| e.stream().filter(x -> x.type().equals("SUCCESS") && x.taskId() != null).map(ExperienceView::taskId).distinct().count() >= 3;
	}
	private static void validate(LearningDecision d, int experiences, int rules) {
		if (d == null || d.findings().size() > 10) throw new IllegalArgumentException();
		Set<Integer> used = new HashSet<>();
		for (LearningDecision.Finding f : d.findings()) {
			if (f == null || !Set.of("NEW", "SUPPORT", "CONFLICT", "EXCEPTION").contains(f.action())
				|| f.experiences() == null || f.experiences().isEmpty() || f.experiences().size() > 20
				|| f.reason() == null || f.reason().length() > 300
				|| f.title() != null && (f.title().length() > 200 || CredentialRedactor.contains(f.title()))
				|| f.content() != null && (f.content().length() > 4000 || CredentialRedactor.contains(f.content()))
				|| !f.action().equals("NEW") && (f.rule() == null || f.rule() < 0 || f.rule() >= rules)
				|| f.action().equals("NEW") && (f.title() == null || f.title().isBlank() || f.title().length() > 100
					|| f.content() == null || f.content().isBlank() || f.content().length() > 1000)) throw new IllegalArgumentException();
			for (Integer ref : f.experiences()) if (ref == null || ref < 0 || ref >= experiences || !used.add(ref)) throw new IllegalArgumentException();
		}
	}
}
