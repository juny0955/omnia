package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 큐레이션 설정·지침·실행")
class CurationAdminApiTests {

	private static final String BASE = "/api/admin/curation";

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration agents;

	@Autowired
	JdbcClient jdbc;

	private String adminAuth() {
		return "Bearer " + adminTokens.issue().token();
	}

	private ResultActions json(MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, adminAuth())
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions getJson(String url) throws Exception {
		return mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, adminAuth()));
	}

	private ResultActions postEmpty(String url) throws Exception {
		return mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, adminAuth()));
	}

	private static String settingBody(UUID modelId, UUID agentId, String cron) {
		return """
			{"enabled":true,"llmModelId":%s,"agentId":%s,"cron":%s,"maxItemsPerRun":7,"itemTimeoutSeconds":45}
			""".formatted(quote(modelId), quote(agentId), quote(cron));
	}

	private static String quote(Object value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	@Test
	@DisplayName("튜닝은 관리자 인증과 범위 검증을 적용한다")
	void tuningAuthenticationAndValidation() throws Exception {
		mvc.perform(get(BASE + "/tuning")).andExpect(status().isUnauthorized());
		mvc.perform(patch(BASE + "/tuning").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
		assertTuningError("{\"rejectBelow\":1}", "반려 기준은 0 이상 1 미만이어야 합니다");
		assertTuningError("{\"maxChanges\":0}", "항목당 변경 한도는 1~100회여야 합니다");
		assertTuningError("{\"clear\":[1]}", "clear는 문자열 배열이어야 합니다");
		assertTuningError("{\"unknown\":1}", "알 수 없는 설정 이름입니다: unknown");
		assertTuningError("{\"clear\":[\"unknown\"]}", "알 수 없는 재정의 해제 항목입니다: unknown");
		assertTuningError("{\"maxChanges\":1,\"clear\":[\"maxChanges\"]}",
			"항목당 변경 한도의 값 변경과 재정의 해제를 동시에 지정할 수 없습니다");
		json(patch(BASE + "/tuning"), "{\"maxChanges\":5}").andExpect(status().isNoContent());
		String body = getJson(BASE + "/tuning").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Integer>read(body, "$.maxChanges.value")).isEqualTo(5);
		assertThat(JsonPath.<String>read(body, "$.maxChanges.source")).isEqualTo("DATABASE");
		json(patch(BASE + "/tuning"), "{\"clear\":[\"maxChanges\"]}").andExpect(status().isNoContent());
	}

	private void assertTuningError(String request, String message) throws Exception {
		String body = json(patch(BASE + "/tuning"), request).andExpect(status().isBadRequest())
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(body, "$.detail")).isEqualTo(message);
	}

	@Test
	@DisplayName("설정은 처음에 꺼져 있고, 수정하면 바뀐 값을 읽는다")
	void settingLifecycle() throws Exception {
		String initial = getJson(BASE + "/settings").andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<Boolean>read(initial, "$.enabled")).isFalse();
		assertThat(JsonPath.<String>read(initial, "$.zone")).isEqualTo("Asia/Seoul");
		assertThat(JsonPath.<String>read(initial, "$.cron")).isNull();

		UUID modelId = UUID.randomUUID();
		json(put(BASE + "/settings"), settingBody(modelId, null, "0 0 3 * * *")).andExpect(status().isNoContent());

		String updated = getJson(BASE + "/settings").andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(updated, "$.enabled")).isTrue();
		assertThat(JsonPath.<String>read(updated, "$.llmModelId")).isEqualTo(modelId.toString());
		assertThat(JsonPath.<String>read(updated, "$.cron")).isEqualTo("0 0 3 * * *");
		assertThat(JsonPath.<String>read(updated, "$.zone")).isEqualTo("Asia/Seoul");
		assertThat(JsonPath.<Integer>read(updated, "$.maxItemsPerRun")).isEqualTo(7);
	}

	@Test
	@DisplayName("시간대를 생략하면 저장된 시간대를 유지한다")
	void omittedZonePreservesStoredZone() throws Exception {
		jdbc.sql("UPDATE curation.setting SET zone = 'Europe/Paris'").update();
		json(put(BASE + "/settings"), settingBody(UUID.randomUUID(), null, "0 0 3 * * *"))
			.andExpect(status().isNoContent());
		assertThat(JsonPath.<String>read(getJson(BASE + "/settings").andReturn().getResponse().getContentAsString(),
			"$.zone")).isEqualTo("Europe/Paris");
	}

	@Test
	@DisplayName("크론 없이도 켤 수 있다")
	void settingWithoutCron() throws Exception {
		json(put(BASE + "/settings"), settingBody(UUID.randomUUID(), null, null)).andExpect(status().isNoContent());

		assertThat(JsonPath.<String>read(getJson(BASE + "/settings").andReturn().getResponse().getContentAsString(),
			"$.cron")).isNull();
	}

	@Test
	@DisplayName("잘못된 설정은 400, 없는 외부 에이전트는 404다")
	void settingErrors() throws Exception {
		json(put(BASE + "/settings"), settingBody(null, null, null)).andExpect(status().isBadRequest());
		json(put(BASE + "/settings"), settingBody(UUID.randomUUID(), null, "not a cron"))
			.andExpect(status().isBadRequest());
		json(put(BASE + "/settings"), "{\"maxItemsPerRun\":1,\"itemTimeoutSeconds\":1}")
			.andExpect(status().isBadRequest());
		json(put(BASE + "/settings"), settingBody(null, UUID.randomUUID(), null)).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("외부 에이전트는 EXTERNAL이고 curation:process 권한이 있어야 고를 수 있다")
	void externalAgentSetting() throws Exception {
		UUID internal = agents.createAgent(AgentType.INTERNAL, "curation-api-internal", null,
			Set.of(Permission.CURATION_PROCESS));
		UUID noPermission = agents.createAgent(AgentType.EXTERNAL, "curation-api-noperm", null, Set.of());
		UUID ok = agents.createAgent(AgentType.EXTERNAL, "curation-api-ok", null,
			Set.of(Permission.CURATION_PROCESS));

		json(put(BASE + "/settings"), settingBody(null, internal, null)).andExpect(status().isBadRequest());
		json(put(BASE + "/settings"), settingBody(null, noPermission, null)).andExpect(status().isBadRequest());
		json(put(BASE + "/settings"), settingBody(null, ok, null)).andExpect(status().isNoContent());

		assertThat(JsonPath.<String>read(getJson(BASE + "/settings").andReturn().getResponse().getContentAsString(),
			"$.agentId")).isEqualTo(ok.toString());
	}

	@Test
	@DisplayName("지침은 처음에 기본값이고, 수정하면 새 버전이 되며, 복원하면 기본값으로 돌아간다")
	void instructionLifecycle() throws Exception {
		String initial = getJson(BASE + "/instructions/KNOWLEDGE").andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(initial, "$.usesDefault")).isTrue();
		assertThat(JsonPath.<Integer>read(initial, "$.version")).isNull();
		assertThat(JsonPath.<String>read(initial, "$.body")).isNotBlank();

		String first = json(put(BASE + "/instructions/knowledge"), "{\"body\":\"내 지침\"}")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Integer>read(first, "$.version")).isEqualTo(1);
		assertThat(JsonPath.<Boolean>read(first, "$.usesDefault")).isFalse();
		String second = json(put(BASE + "/instructions/KNOWLEDGE"), "{\"body\":\"둘째\"}").andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<Integer>read(second, "$.version")).isEqualTo(2);
		assertThat(JsonPath.<String>read(getJson(BASE + "/instructions/KNOWLEDGE").andReturn().getResponse()
			.getContentAsString(), "$.body")).isEqualTo("둘째");

		String restored = postEmpty(BASE + "/instructions/KNOWLEDGE/restore").andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();
		assertThat(JsonPath.<Boolean>read(restored, "$.usesDefault")).isTrue();
		assertThat(JsonPath.<String>read(restored, "$.body")).isEqualTo(JsonPath.read(initial, "$.body"));
	}

	@Test
	@DisplayName("PROJECT 지침을 조회하고 수정한 뒤 복원한다")
	void projectInstructionLifecycle() throws Exception {
		getJson(BASE + "/instructions/PROJECT").andExpect(status().isOk());
		json(put(BASE + "/instructions/PROJECT"), "{\"body\":\"프로젝트 지침\"}")
			.andExpect(status().isOk());
		postEmpty(BASE + "/instructions/PROJECT/restore").andExpect(status().isOk());
	}

	@Test
	@DisplayName("빈 본문과 알 수 없는 도메인은 거부한다")
	void instructionErrors() throws Exception {
		json(put(BASE + "/instructions/KNOWLEDGE"), "{\"body\":\" \"}").andExpect(status().isBadRequest());
		getJson(BASE + "/instructions/unknown").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("꺼져 있을 때 수동 실행은 202로 이력 id를 주고 건너뜀으로 남는다")
	void manualRunWhenDisabled() throws Exception {
		String body = postEmpty(BASE + "/runs").andExpect(status().isAccepted()).andReturn().getResponse()
			.getContentAsString();
		String runId = JsonPath.read(body, "$.id");

		String detail = getJson(BASE + "/runs/" + runId).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<String>read(detail, "$.run.status")).isEqualTo("SKIPPED");
		assertThat(JsonPath.<Object>read(detail, "$.run.learning")).isNull();
		String list = getJson(BASE + "/runs").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<Object>>read(list, "$[?(@.id == '" + runId + "')].learning"))
			.containsExactly((Object)null);
		assertThat(JsonPath.<String>read(detail, "$.run.triggerType")).isEqualTo("MANUAL");
		assertThat(JsonPath.<String>read(detail, "$.run.errorMessage")).contains("꺼져 있습니다");
		assertThat(JsonPath.<List<Object>>read(detail, "$.items")).isEmpty();
	}

	@Test
	@DisplayName("외부 에이전트가 선택돼 있으면 수동 실행은 선점 없이 지원하지 않음 사유로 건너뛴다")
	void manualRunWithExternalAgent() throws Exception {
		UUID external = agents.createAgent(AgentType.EXTERNAL, "curation-api-run", null,
			Set.of(Permission.CURATION_PROCESS));
		json(put(BASE + "/settings"), settingBody(null, external, null)).andExpect(status().isNoContent());

		String runId = JsonPath.read(postEmpty(BASE + "/runs").andExpect(status().isAccepted()).andReturn()
			.getResponse().getContentAsString(), "$.id");

		String detail = getJson(BASE + "/runs/" + runId).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(detail, "$.run.status")).isEqualTo("SKIPPED");
		assertThat(JsonPath.<String>read(detail, "$.run.errorMessage")).contains("아직 지원하지 않습니다");
		assertThat(JsonPath.<String>read(detail, "$.run.agentId")).isEqualTo(external.toString());
	}

	@Test
	@DisplayName("실행 이력 목록과 상세를 조회한다")
	void runHistory() throws Exception {
		UUID runId = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO curation.run (id, trigger_type, status, finished_at, model)
			VALUES (?, 'SCHEDULE', 'SUCCEEDED', now(), 'test-model')
			""").param(runId).update();
		jdbc.sql("""
			INSERT INTO curation.run_item (run_id, inbox_id, outcome, result, started_at, finished_at, input_tokens,
			                               output_tokens)
			VALUES (?, ?, 'SUCCEEDED', 'COMPLETED', now(), now(), 10, 4)
			""").params(runId, UUID.randomUUID()).update();
		jdbc.sql("INSERT INTO curation.run_instruction (run_id, domain, version) VALUES (?, 'KNOWLEDGE', 2)")
			.param(runId).update();

		jdbc.sql("INSERT INTO curation.run_learning VALUES (?, 9, 1, 2, 3, 4, 5, 6)").param(runId).update();

		String list = getJson(BASE + "/runs?status=succeeded").andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<List<String>>read(list, "$[*].id")).contains(runId.toString());
		assertThat(JsonPath.<List<Integer>>read(list, "$[?(@.id == '" + runId + "')].learning.examined"))
			.containsExactly(9);

		String detail = getJson(BASE + "/runs/" + runId).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<String>read(detail, "$.run.model")).isEqualTo("test-model");
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.examined")).isEqualTo(9);
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.duplicates")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.proposed")).isEqualTo(2);
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.attached")).isEqualTo(3);
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.findings")).isEqualTo(4);
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.suppressed")).isEqualTo(5);
		assertThat(JsonPath.<Integer>read(detail, "$.run.learning.deferred")).isEqualTo(6);
		assertThat(JsonPath.<Integer>read(detail, "$.run.succeededItems")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(detail, "$.run.inputTokens")).isEqualTo(10);
		assertThat(JsonPath.<List<String>>read(detail, "$.items[*].result")).containsExactly("COMPLETED");
		assertThat(JsonPath.<List<Integer>>read(detail, "$.instructions[*].version")).containsExactly(2);

		getJson(BASE + "/runs/" + UUID.randomUUID()).andExpect(status().isNotFound());
		getJson(BASE + "/runs?status=BOGUS").andExpect(status().isBadRequest());
		getJson(BASE + "/runs?limit=0").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("관리자 인증 없이는 접근할 수 없다")
	void requiresAdmin() throws Exception {
		mvc.perform(get(BASE + "/settings")).andExpect(status().isUnauthorized());
		mvc.perform(put(BASE + "/settings")).andExpect(status().isUnauthorized());
		mvc.perform(get(BASE + "/instructions/KNOWLEDGE")).andExpect(status().isUnauthorized());
		mvc.perform(post(BASE + "/runs")).andExpect(status().isUnauthorized());
		mvc.perform(get(BASE + "/runs")).andExpect(status().isUnauthorized());
	}
}
