package dev.junyoung.omnia.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.curation.internal.maintenance.ChatMaintenanceLlm;
import dev.junyoung.omnia.memory.learning.LearningDecision;
import dev.junyoung.omnia.project.task.CreateTaskCommand;
import dev.junyoung.omnia.project.task.TaskWriter;

@DisplayName("메모리 회귀: 경험부터 승인·피드백·유지보수까지")
class MemoryRegressionFlowTests extends MemoryRegressionSupport {
	@Autowired TaskWriter tasks;

	@Test
	@DisplayName("경험 제출→학습→승인→피드백→유지보수 재제안→승인까지 한 흐름으로 이어진다")
	void fullFlow() throws Exception {
		UUID a = observe("PREFERENCE", "배포 전 스테이징 확인", null);
		UUID b = observe("CORRECTION", "커밋 메시지는 한국어", null);
		UUID c = observe("PREFERENCE", "주석은 최소화", null);
		UUID d = observe("PREFERENCE", "PR은 작게 유지", null);
		// 작업 없는 정정은 단독으로는 보류되므로 선호와 같은 규칙의 근거로 묶는다.
		useLearning(input -> {
			var findings = new java.util.ArrayList<LearningDecision.Finding>();
			var grouped = input.experiences().stream().filter(e -> e.observation().contains("스테이징") || e.observation().contains("한국어"))
				.map(e -> e.ref()).toList();
			findings.add(new LearningDecision.Finding("NEW", grouped, "규칙 배포 전 스테이징 확인", "항상 스테이징 배포를 확인한다", null, true, "근거"));
			input.experiences().stream().filter(e -> !grouped.contains(e.ref())).forEach(e -> findings.add(new LearningDecision.Finding(
				"NEW", List.of(e.ref()), "규칙 " + e.observation(), "항상 " + e.observation(), null, true, "근거")));
			return new LearningDecision(findings);
		});
		enableMemoryCuration();

		String learned = runMemoryCuration();
		assertThat(JsonPath.<String>read(learned, "$.status")).isEqualTo("SUCCEEDED");
		assertThat(JsonPath.<String>read(learned, "$.learningStatus")).isEqualTo("SUCCEEDED");
		var created = pending();
		assertThat(created).hasSize(3).allSatisfy(p -> assertThat(p.get("action")).isEqualTo("CREATE"));
		var evidenceSizes = created.stream().map(p -> {
			try { return JsonPath.<List<?>>read(json(adminGet("/api/admin/memory/proposals/" + p.get("id"))), "$.evidence").size(); }
			catch (Exception e) { throw new IllegalStateException(e); }
		}).toList();
		assertThat(evidenceSizes).containsExactlyInAnyOrder(2, 1, 1);
		for (UUID id : List.of(a, b, c, d)) assertThat(experienceStatus(id)).isEqualTo("DONE");

		assertThat(visibleTitles()).isEmpty();
		for (var p : created) decide(p, "APPROVE");
		adminPost("/api/admin/memory", Map.of("approve", true, "draft",
			Map.of("title", "프로젝트 규칙", "content", "프로젝트 본문", "scope", "PROJECT", "scopeKey", projectId.toString()),
			"experienceIds", List.of()));
		assertThat(visibleTitles()).hasSize(4).first().isEqualTo("프로젝트 규칙");
		search(projectId)
			.andExpect(jsonPath(CONTENT + ".memories[0].scope").value("PROJECT"))
			.andExpect(jsonPath(CONTENT + ".memories[1].scope").value("GLOBAL"))
			.andExpect(jsonPath(CONTENT + ".memories[1].version").value(1))
			.andExpect(jsonPath(CONTENT + ".memories[1].id").exists());

		UUID taskA = tasks.create(new CreateTaskCommand(projectId, null, "작업 A", null, null, null)).id();
		Map<String, UUID> ids = new java.util.HashMap<>();
		for (var m : memory.list()) ids.put(m.title(), m.id());
		UUID ruleA = ids.get("규칙 배포 전 스테이징 확인");
		var first = Map.<String, Object>of("memoryId", ruleA, "version", 1, "outcome", "INCORRECT", "reason", "틀림",
			"projectId", projectId, "taskId", taskA);
		success(agent, "memory_feedback", first).andExpect(jsonPath(CONTENT + ".duplicate").value(false));
		success(agent, "memory_feedback", first).andExpect(jsonPath(CONTENT + ".duplicate").value(true));
		success(agent, "memory_feedback", Map.of("memoryId", ruleA, "version", 1, "outcome", "INCORRECT", "reason", "틀림",
			"projectId", projectId)).andExpect(jsonPath(CONTENT + ".duplicate").value(false));
		success(agent, "memory_feedback", Map.of("memoryId", ruleA, "version", 1, "outcome", "CORRECTED", "reason", "사용자 정정",
			"requestId", "fix-1")).andExpect(jsonPath(CONTENT + ".duplicate").value(false));
		assertThat(JsonPath.<List<?>>read(json(adminGet("/api/admin/memory/" + ruleA + "/feedback")), "$")).hasSize(3);
		for (String title : List.of("규칙 PR은 작게 유지", "규칙 주석은 최소화"))
			success(agent, "memory_feedback", Map.of("memoryId", ids.get(title), "version", 1, "outcome", "OUTDATED", "reason", "낡음"));

		when(maintenanceLlm.decide(any(), any(), any())).thenAnswer(inv -> {
			String input = inv.getArgument(2);
			if (input.contains("스테이징")) return new ChatMaintenanceLlm.Decision("EDIT", "내용 보정", "규칙 스테이징 수정", "항상 스테이징 배포를 확인한다");
			if (input.contains("PR은")) return new ChatMaintenanceLlm.Decision("SUSPEND", "일시 중지", null, null);
			return new ChatMaintenanceLlm.Decision("ARCHIVE", "폐기", null, null);
		});
		String maintained = runMemoryCuration();
		assertThat(JsonPath.<String>read(maintained, "$.maintenanceStatus")).isEqualTo("SUCCEEDED");
		assertThat(JsonPath.<Integer>read(maintained, "$.maintenanceResult.proposed")).isEqualTo(3);
		var reproposed = pending();
		assertThat(reproposed).extracting(p -> p.get("action")).containsExactlyInAnyOrder("EDIT", "SUSPEND", "ARCHIVE");
		assertThat(visibleTitles()).hasSize(4);
		for (var p : reproposed) decide(p, "APPROVE");

		assertThat(visibleTitles()).containsExactly("프로젝트 규칙", "규칙 스테이징 수정");
		search(projectId).andExpect(jsonPath(CONTENT + ".memories[1].version").value(2));
		assertThat(revisions(ruleA)).containsExactly("1:CREATE", "2:EDIT");
		assertThat(revisions(ids.get("규칙 PR은 작게 유지"))).containsExactly("1:CREATE", "2:SUSPEND");
		assertThat(revisions(ids.get("규칙 주석은 최소화"))).containsExactly("1:CREATE", "2:ARCHIVE");
	}

	@Test
	@DisplayName("대기·거절 제안과 중지·보관 규칙은 검색과 컨텍스트에 나오지 않는다")
	void hiddenUntilApprovedAndActive() throws Exception {
		var pending = proposals.propose(new MemoryDraft("대기 규칙", "대기 본문", "GLOBAL", null), List.of(), false);
		var rejected = proposals.propose(new MemoryDraft("거절 규칙", "거절 본문", "GLOBAL", null), List.of(), false);
		decide(Map.of("id", rejected.id(), "version", rejected.version()), "REJECT");
		for (String title : List.of("중지 규칙", "보관 규칙", "활성 규칙")) {
			var p = proposals.propose(new MemoryDraft(title, title + " 본문", "GLOBAL", null), List.of(), false);
			proposals.decide(p.id(), p.version(), "APPROVE");
		}
		for (var m : memory.list()) {
			if (m.title().equals("중지 규칙")) adminPost("/api/admin/memory/" + m.id(), Map.of("version", m.version(), "action", "SUSPEND"));
			if (m.title().equals("보관 규칙")) adminPost("/api/admin/memory/" + m.id(), Map.of("version", m.version(), "action", "ARCHIVE"));
		}
		assertThat(visibleTitles()).containsExactly("활성 규칙");
		assertThat(proposals.get(pending.id()).status()).isEqualTo("PENDING");
	}

	private List<String> revisions(UUID memoryId) {
		return jdbc.sql("SELECT version || ':' || action FROM memory.revision WHERE memory_id = ? ORDER BY version")
			.param(memoryId).query(String.class).list();
	}
}
