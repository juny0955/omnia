package dev.junyoung.omnia.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import dev.junyoung.omnia.runtime.StubInternalAgentConfig;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, StubInternalAgentConfig.class})
@Transactional
@DisplayName("관리 API: 런타임 프로필·트리거·실행 이력")
class RuntimeAdminApiTests {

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

	private String profileBody(UUID agentId, String name) {
		return """
			{"agentId":"%s","name":"%s","kind":"STUB","llmModelId":"%s","promptAssetId":"%s",
			 "maxItemsPerRun":20,"itemTimeoutSeconds":120}
			""".formatted(agentId, name, UUID.randomUUID(), UUID.randomUUID());
	}

	private String registerProfile(UUID agentId, String name) throws Exception {
		String body = json(post("/api/admin/runtime/profiles"), profileBody(agentId, name))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	@Test
	@DisplayName("프로필을 등록·조회·수정·삭제한다")
	void profileLifecycle() throws Exception {
		UUID agentId = agents.createAgent(AgentType.INTERNAL, "runtime-api-agent", null, Set.of());
		String profileId = registerProfile(agentId, "기본");

		String list = getJson("/api/admin/runtime/profiles?agentId=" + agentId).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> found = JsonPath.read(list, "$");
		assertThat(found).singleElement().satisfies(p -> assertThat(p)
			.containsEntry("id", profileId).containsEntry("name", "기본").containsEntry("enabled", true)
			.containsEntry("maxItemsPerRun", 20));

		json(put("/api/admin/runtime/profiles/" + profileId), """
			{"name":"수정","kind":"STUB","llmModelId":"%s","promptAssetId":"%s","maxItemsPerRun":5,
			 "itemTimeoutSeconds":30,"enabled":false}
			""".formatted(UUID.randomUUID(), UUID.randomUUID())).andExpect(status().isNoContent());
		String updated = getJson("/api/admin/runtime/profiles?agentId=" + agentId).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<List<Boolean>>read(updated, "$[*].enabled")).containsExactly(false);

		mvc.perform(delete("/api/admin/runtime/profiles/" + profileId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNoContent());
		mvc.perform(delete("/api/admin/runtime/profiles/" + profileId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("없는 에이전트는 404, 외부 에이전트와 잘못된 값은 400, 이름 중복은 409다")
	void profileErrors() throws Exception {
		json(post("/api/admin/runtime/profiles"), profileBody(UUID.randomUUID(), "x")).andExpect(status().isNotFound());

		UUID external = agents.createAgent(AgentType.EXTERNAL, "runtime-api-external", null, Set.of());
		json(post("/api/admin/runtime/profiles"), profileBody(external, "x")).andExpect(status().isBadRequest());

		UUID internal = agents.createAgent(AgentType.INTERNAL, "runtime-api-dup", null, Set.of());
		json(post("/api/admin/runtime/profiles"), profileBody(internal, " ")).andExpect(status().isBadRequest());
		json(post("/api/admin/runtime/profiles"), """
			{"agentId":"%s","name":"p","kind":"STUB","llmModelId":"%s","promptAssetId":"%s"}
			""".formatted(internal, UUID.randomUUID(), UUID.randomUUID())).andExpect(status().isBadRequest());

		json(post("/api/admin/runtime/profiles"), profileBody(internal, "x").replace("STUB", "UNKNOWN"))
			.andExpect(status().isBadRequest());

		registerProfile(internal, "중복");
		json(post("/api/admin/runtime/profiles"), profileBody(internal, "중복")).andExpect(status().isConflict());
	}

	@Test
	@DisplayName("스케줄 트리거를 추가·조회·수정·삭제하고 zone을 생략하면 Asia/Seoul이다")
	void scheduleLifecycle() throws Exception {
		UUID agentId = agents.createAgent(AgentType.INTERNAL, "runtime-api-schedule", null, Set.of());
		String profileId = registerProfile(agentId, "스케줄");

		String created = json(post("/api/admin/runtime/profiles/" + profileId + "/triggers"),
			"{\"cron\":\"0 0 3 * * *\"}").andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString();
		String triggerId = JsonPath.read(created, "$.id");

		String list = getJson("/api/admin/runtime/profiles/" + profileId + "/triggers").andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		List<Map<String, Object>> triggers = JsonPath.read(list, "$");
		assertThat(triggers).singleElement().satisfies(t -> assertThat(t)
			.containsEntry("cron", "0 0 3 * * *").containsEntry("zone", "Asia/Seoul")
			.containsEntry("type", "SCHEDULE").containsEntry("enabled", true));

		json(put("/api/admin/runtime/triggers/" + triggerId),
			"{\"cron\":\"0 */30 * * * *\",\"zone\":\"UTC\",\"enabled\":false}").andExpect(status().isNoContent());
		String updated = getJson("/api/admin/runtime/profiles/" + profileId + "/triggers").andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<List<String>>read(updated, "$[*].cron")).containsExactly("0 */30 * * * *");

		mvc.perform(delete("/api/admin/runtime/triggers/" + triggerId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNoContent());
		mvc.perform(delete("/api/admin/runtime/triggers/" + triggerId).header(HttpHeaders.AUTHORIZATION, adminAuth()))
			.andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("잘못된 크론식·시간대나 없는 프로필은 거부한다")
	void scheduleErrors() throws Exception {
		UUID agentId = agents.createAgent(AgentType.INTERNAL, "runtime-api-schedule-err", null, Set.of());
		String profileId = registerProfile(agentId, "스케줄");

		json(post("/api/admin/runtime/profiles/" + profileId + "/triggers"), "{\"cron\":\"not a cron\"}")
			.andExpect(status().isBadRequest());
		json(post("/api/admin/runtime/profiles/" + profileId + "/triggers"),
			"{\"cron\":\"0 0 3 * * *\",\"zone\":\"Nowhere/Land\"}").andExpect(status().isBadRequest());
		json(post("/api/admin/runtime/profiles/" + UUID.randomUUID() + "/triggers"), "{\"cron\":\"0 0 3 * * *\"}")
			.andExpect(status().isNotFound());
		json(put("/api/admin/runtime/triggers/" + UUID.randomUUID()),
			"{\"cron\":\"0 0 3 * * *\",\"zone\":\"UTC\",\"enabled\":true}").andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("실행 이력 목록과 상세를 조회한다")
	void runHistory() throws Exception {
		UUID agentId = UUID.randomUUID();
		UUID profileId = UUID.randomUUID();
		UUID runId = UUID.randomUUID();
		jdbc.sql("""
			INSERT INTO runtime.run (id, agent_id, profile_id, kind, trigger_type, status, finished_at)
			VALUES (?, ?, ?, 'STUB', 'MANUAL', 'SUCCEEDED', now())
			""").params(runId, agentId, profileId).update();
		jdbc.sql("""
			INSERT INTO runtime.run_item (run_id, subject_type, subject_id, outcome, result, started_at, finished_at,
			                              input_tokens, output_tokens)
			VALUES (?, 'INBOX_ITEM', ?, 'SUCCEEDED', 'PROMOTED', now(), now(), 10, 4)
			""").params(runId, UUID.randomUUID()).update();

		String list = getJson("/api/admin/runtime/runs?agentId=" + agentId + "&status=succeeded")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(list, "$[*].id")).containsExactly(runId.toString());
		assertThat(JsonPath.<Integer>read(list, "$[0].succeededItems")).isEqualTo(1);

		String detail = getJson("/api/admin/runtime/runs/" + runId).andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();
		assertThat(JsonPath.<String>read(detail, "$.run.status")).isEqualTo("SUCCEEDED");
		assertThat(JsonPath.<List<String>>read(detail, "$.items[*].result")).containsExactly("PROMOTED");

		getJson("/api/admin/runtime/runs/" + UUID.randomUUID()).andExpect(status().isNotFound());
		getJson("/api/admin/runtime/runs?status=BOGUS").andExpect(status().isBadRequest());
		getJson("/api/admin/runtime/runs?limit=0").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("관리자 인증 없이는 접근할 수 없다")
	void requiresAdmin() throws Exception {
		mvc.perform(get("/api/admin/runtime/profiles")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/admin/runtime/runs")).andExpect(status().isUnauthorized());
	}
}
