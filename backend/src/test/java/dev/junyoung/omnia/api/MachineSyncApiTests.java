package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import com.jayway.jsonpath.JsonPath;
import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@DisplayName("머신 동기화 API")
@SpringBootTest(properties = "omnia.version=v1.2.3")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class MachineSyncApiTests {
	@Autowired MockMvc mvc;
	@Autowired AgentAdministration agents;
	@Autowired Machines machines;
	@Autowired AdminTokenStore tokens;

	@Test
	@DisplayName("머신 API 성공과 오류에 버전 헤더를 제공한다")
	void returnsVersionHeaders() throws Exception {
		UUID machine = machines.create("version-machine", null);
		String auth = "Bearer " + machines.issueToken(machine, null).token();
		for (String path : new String[] {"/api/machine/me", "/api/machine/assets", "/api/machine/assets/" + UUID.randomUUID()}) {
			mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(header().string("X-Omnia-Server-Version", "v1.2.3"))
				.andExpect(header().string("X-Omnia-Min-Cli-Version", "v0.9.0"));
			mvc.perform(get(path)).andExpect(status().isUnauthorized())
				.andExpect(header().string("X-Omnia-Server-Version", "v1.2.3"))
				.andExpect(header().string("X-Omnia-Min-Cli-Version", "v0.9.0"));
		}
		mvc.perform(get("/api/admin/login")).andExpect(header().doesNotExist("X-Omnia-Server-Version"));
	}

	@Test
	@DisplayName("허용된 최신 자산과 신원을 조회한다")
	void readsAssets() throws Exception {
		UUID agent = machines.create("sync-machine", null);
		String auth = "Bearer " + machines.issueToken(agent, null).token();
		String admin = "Bearer " + tokens.issue().token();
		String body = "{\"type\":\"SKILL\",\"name\":\"sample\",\"target\":\"COMMON\",\"files\":[{\"path\":\"SKILL.md\",\"content\":\"one\"}]}";
		String response = mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(response, "$.id");
		mvc.perform(get("/api/machine/assets/" + id).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
		mvc.perform(get("/api/machine/assets/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
		mvc.perform(put("/api/admin/assets/" + id + "/access/" + agent).header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNoContent());
		mvc.perform(post("/api/admin/assets/" + id + "/versions").header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON).content("{\"files\":[{\"path\":\"SKILL.md\",\"content\":\"two\"}]}" )).andExpect(status().isCreated());
		mvc.perform(get("/api/machine/me").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(agent.toString())).andExpect(jsonPath("$.name").value("sync-machine"));
		mvc.perform(get("/api/machine/assets").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id)).andExpect(jsonPath("$[0].version").value(2)).andExpect(jsonPath("$[0].description").doesNotExist());
		mvc.perform(get("/api/machine/assets/" + id).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.files[0].content").value("two"));
		mvc.perform(get("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
		mvc.perform(get("/mcp").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
		String agentAuth = "Bearer " + agents.issueToken(agents.createAgent("separate-agent", null, Set.of()), null).token();
		mvc.perform(get("/api/machine/me").header(HttpHeaders.AUTHORIZATION, agentAuth)).andExpect(status().isForbidden());
		machines.update(agent, "sync-machine", null, "DISABLED");
		mvc.perform(get("/api/machine/me").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isUnauthorized());
		machines.update(agent, "sync-machine", null, "ACTIVE");
		var issued = machines.issueToken(agent, null);
		machines.revokeToken(issued.credentialId());
		mvc.perform(get("/api/machine/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + issued.token())).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("유효한 머신 토큰만 허용한다")
	void rejectsOtherTokens() throws Exception {
		for (String path : new String[] {"/api/machine/me", "/api/machine/assets", "/api/machine/assets/" + UUID.randomUUID()}) {
			mvc.perform(get(path)).andExpect(status().isUnauthorized());
			mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer omnm_unknown")).andExpect(status().isUnauthorized());
			mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue().token())).andExpect(status().isForbidden());
		}
	}
	@Test
	@DisplayName("에이전트의 소속 머신을 설정하고 해제한다")
	void assignsMachine() throws Exception {
		UUID machine = machines.create("membership-machine", null);
		UUID agent = agents.createAgent("membership-agent", null, Set.of());
		String admin = "Bearer " + tokens.issue().token();
		String path = "/api/admin/agents/" + agent;
		String body = "{\"name\":\"membership-agent\",\"permissions\":[],\"status\":\"ACTIVE\",\"machineId\":\"" + machine + "\"}";
		mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
		mvc.perform(get("/api/admin/agents").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(jsonPath("$[?(@.id == '" + agent + "')].machineId").value(org.hamcrest.Matchers.hasItem(machine.toString())));
		agents.setMachine(agent, null);
		org.assertj.core.api.Assertions.assertThat(agents.listAgents()).filteredOn(a -> a.id().equals(agent)).singleElement().extracting(a -> a.machineId()).isNull();
	}

}
