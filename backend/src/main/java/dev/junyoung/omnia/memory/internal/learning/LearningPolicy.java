package dev.junyoung.omnia.memory.internal.learning;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import dev.junyoung.omnia.memory.ExperienceView;
import dev.junyoung.omnia.memory.MemoryView;
import dev.junyoung.omnia.memory.learning.LearningDecision;

/**
 * 학습 분석의 결정적 규칙. 중복 제거, 근거 기준, 적용 범위, 거절 억제, 모델 출력 검증을 모델과 저장소 없이 판단한다.
 * 기준은 초기 가설이며 자동 승인에 쓰지 않는다.
 */
final class LearningPolicy {

	static final int EXPLICIT_PREFERENCES = 1;
	static final int CORRECTION_TASKS = 2;
	static final int SUCCESS_TASKS = 3;
	static final int MAX_FINDINGS = 10;
	static final int MAX_REFS = 20;
	static final int MAX_TITLE = 100;
	static final int MAX_CONTENT = 1000;
	static final int MAX_REASON = 300;
	private static final Set<String> ACTIONS = Set.of("NEW", "SUPPORT", "CONFLICT", "EXCEPTION");

	private LearningPolicy() {
	}

	static String normalize(String text) {
		return text == null ? "" : text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	/** 같은 유형·같은 작업·같은 내용이면 같은 키다. 재전송과 같은 작업 안의 반복이 하나로 합쳐진다. */
	static String dedupKey(ExperienceView e) {
		return sha(e.type() + "|" + e.projectId() + "|" + taskKey(e) + "|" + normalize(e.observation()) + "|" + normalize(e.feedback()));
	}

	static String taskKey(ExperienceView e) {
		if (e.taskId() != null)
			return "task:" + e.taskId();
		return e.agentId() != null ? "agent:" + e.agentId() : "unknown";
	}

	/** 독립 작업 수로 세는 것은 작업 id가 있는 경험뿐이다. */
	static int independentTasks(List<ExperienceView> evidence, String type) {
		return (int) evidence.stream().filter(e -> type.equals(e.type()) && e.taskId() != null)
			.map(ExperienceView::taskId).distinct().count();
	}

	/** 명시적 선호 1회, 독립 작업의 동일 교정 2회, 독립 작업의 성공 3회 중 하나를 채우면 후보로 만든다. */
	static boolean ready(List<ExperienceView> evidence, boolean explicit) {
		long preferences = evidence.stream().filter(e -> "PREFERENCE".equals(e.type())).count();
		return explicit && preferences >= EXPLICIT_PREFERENCES
			|| independentTasks(evidence, "CORRECTION") >= CORRECTION_TASKS
			|| independentTasks(evidence, "SUCCESS") >= SUCCESS_TASKS;
	}

	/** 근거가 단일 프로젝트에서만 나왔으면 그 프로젝트로 좁히고, 아니면 전역이다. 기기·도구 범위는 만들지 않는다. */
	static Scope scope(List<ExperienceView> evidence) {
		Set<UUID> projects = evidence.stream().map(ExperienceView::projectId).filter(java.util.Objects::nonNull)
			.collect(Collectors.toSet());
		return projects.size() == 1 ? new Scope("PROJECT", projects.iterator().next().toString()) : new Scope("GLOBAL", null);
	}

	record Scope(String scope, String key) {
	}

	/** 범위와 정규화한 본문이 같으면 같은 규칙이다. 제목은 보지 않는다. */
	static boolean sameRule(MemoryView rule, Scope scope, String content) {
		return rule.scope().equals(scope.scope()) && java.util.Objects.equals(rule.scopeKey(), scope.key())
			&& normalize(rule.content()).equals(normalize(content));
	}

	static Optional<MemoryView> findSame(List<MemoryView> rules, Scope scope, String content) {
		return rules.stream().filter(r -> sameRule(r, scope, content)).findFirst();
	}

	/** 사람이 거절했거나 보관한 규칙에 대한 근거는 후보로도 신호로도 만들지 않는다. */
	static boolean suppressed(MemoryView rule) {
		return "REJECTED".equals(rule.status()) || "ARCHIVED".equals(rule.status());
	}

	/** 모델 출력을 경계에서 검증한다. 잘못된 항목은 버리고, 한 경험은 첫 항목에만 쓴다. */
	static List<LearningDecision.Finding> validate(LearningDecision decision, int experiences, int rules) {
		List<LearningDecision.Finding> valid = new ArrayList<>();
		Set<Integer> used = new HashSet<>();
		for (LearningDecision.Finding f : decision.findings()) {
			if (valid.size() >= MAX_FINDINGS)
				break;
			if (f == null || f.action() == null || !ACTIONS.contains(f.action()) || f.experiences() == null
				|| f.experiences().isEmpty() || f.experiences().size() > MAX_REFS)
				continue;
			List<Integer> refs = f.experiences().stream().filter(java.util.Objects::nonNull).distinct().toList();
			boolean inRange = refs.size() == f.experiences().size()
				&& refs.stream().allMatch(r -> r >= 0 && r < experiences) && refs.stream().noneMatch(used::contains);
			boolean isNew = f.action().equals("NEW");
			// 출력 스키마에서 rule이 필수라 모델은 NEW에도 값을 채운다.
			Integer rule = isNew ? null : f.rule();
			boolean ruleOk = isNew || rule != null && rule >= 0 && rule < rules;
			String title = f.title() == null ? "" : f.title().strip();
			String content = f.content() == null ? "" : f.content().strip();
			String reason = f.reason() == null ? "" : f.reason().strip();
			boolean textOk = reason.length() <= MAX_REASON
				&& (!isNew || !title.isEmpty() && title.length() <= MAX_TITLE && !content.isEmpty() && content.length() <= MAX_CONTENT);
			if (!inRange || !ruleOk || !textOk)
				continue;
			used.addAll(refs);
			valid.add(new LearningDecision.Finding(f.action(), refs, title, content, rule, f.explicit(), reason));
		}
		return valid;
	}

	private static String sha(String value) {
		try {
			return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
				.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
