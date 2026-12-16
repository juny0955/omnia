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
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 자산 관리")
class AssetAdminApiTests {
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired AgentAdministration agents;

	@Test
	@DisplayName("자산과 버전을 관리하고 접근을 허용하고 회수한다")
	void managesAssets() throws Exception {
		String auth = "Bearer " + tokens.issue().token();
		String body = "{\"type\":\"SKILL\",\"name\":\"sample\",\"target\":\"COMMON\",\"files\":[{\"path\":\"SKILL.md\",\"content\":\"one\"}]}";
		String response = mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(response, "$.id");
		String base = "/api/admin/assets/" + id;
		mvc.perform(get("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("sample"));
		mvc.perform(post(base + "/versions").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content("{\"files\":[{\"path\":\"SKILL.md\",\"content\":\"two\"}]}"))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(2));
		mvc.perform(get(base + "/versions").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
		mvc.perform(get(base + "/versions/1").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.files[0].content").value("one"));
		UUID agent = agents.createAgent("asset-agent", null, Set.of());
		mvc.perform(put(base + "/access/" + agent).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(get(base + "/access").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$[0].agentId").value(agent.toString()));
		mvc.perform(delete(base + "/access/" + agent).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(get(base + "/access").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	@DisplayName("인증과 파일 경로를 검증한다")
	void validatesRequests() throws Exception {
		mvc.perform(get("/api/admin/assets")).andExpect(status().isUnauthorized());
		String auth = "Bearer " + tokens.issue().token();
		mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
			.content("{\"type\":\"SKILL\",\"name\":\"sample\",\"target\":\"COMMON\",\"files\":[{\"path\":\"../bad\",\"content\":\"x\"}]}"))
			.andExpect(status().isBadRequest());
	}
}
