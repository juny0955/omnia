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
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API: 자산 관리")
class AssetAdminApiTests {
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired Machines machines;

	@Test
	@DisplayName("자산과 버전을 관리하고 접근을 허용하고 회수한다")
	void managesAssets() throws Exception {
		String auth = "Bearer " + tokens.issue().token();
		String body = "{\"type\":\"SKILL\",\"name\":\"sample\",\"target\":\"COMMON\",\"files\":[{\"path\":\"SKILL.md\",\"content\":\"one\"}]}";
		String response = mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(response, "$.id");
		String base = "/api/admin/assets/" + id;
		mvc.perform(get("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.name == 'sample')].name").value(org.hamcrest.Matchers.hasItem("sample")));
		mvc.perform(post(base + "/versions").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content("{\"files\":[{\"path\":\"SKILL.md\",\"content\":\"two\"}]}"))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.version").value(2));
		mvc.perform(get(base + "/versions").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
		mvc.perform(get(base + "/versions/1").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$.files[0].content").value("one"));
		UUID agent = machines.create("asset-machine", null);
		mvc.perform(put(base + "/access/" + agent).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(get(base + "/access").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk()).andExpect(jsonPath("$[0].machineId").value(agent.toString()));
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
	@Test
	@DisplayName("잘못된 지침 등록과 게시는 400을 반환한다")
	void rejectsInvalidInstruction() throws Exception {
		String auth = "Bearer " + tokens.issue().token();
		String prefix = "{\"type\":\"INSTRUCTION\",\"name\":\"instruction\",\"target\":\"COMMON\",\"files\":[{\"path\":\"INSTRUCTION.md\",\"content\":\"";
		mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
			.content(prefix + " \"}]}" )).andExpect(status().isBadRequest());
		String response = mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
			.content(prefix + "valid\"}]}" )).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(response, "$.id");
		mvc.perform(post("/api/admin/assets/" + id + "/versions").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
			.content("{\"files\":[{\"path\":\"INSTRUCTION.md\",\"content\":\"<!-- omnia:end -->\"}]}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("기본 자산을 멱등하게 지정하고 기존 접근을 유지한다")
	void managesDefaults() throws Exception {
		String auth = "Bearer " + tokens.issue().token();
		String body = "{\"type\":\"SKILL\",\"name\":\"default-test\",\"target\":\"COMMON\",\"files\":[{\"path\":\"SKILL.md\",\"content\":\"one\"}]}";
		String response = mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(response, "$.id");
		String other = "{\"type\":\"SKILL\",\"name\":\"not-default\",\"target\":\"COMMON\",\"files\":[{\"path\":\"SKILL.md\",\"content\":\"one\"}]}";
		String otherId = JsonPath.read(mvc.perform(post("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth)
			.contentType(MediaType.APPLICATION_JSON).content(other)).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id");
		String path = "/api/admin/assets/" + id + "/default";
		mvc.perform(put(path)).andExpect(status().isUnauthorized());
		mvc.perform(delete(path)).andExpect(status().isUnauthorized());
		mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(get("/api/admin/assets").header(HttpHeaders.AUTHORIZATION, auth))
			.andExpect(jsonPath("$[?(@.name == 'default-test')].isDefault").value(org.hamcrest.Matchers.hasItem(true)));
		String machine = JsonPath.read(mvc.perform(post("/api/admin/machines").header(HttpHeaders.AUTHORIZATION, auth)
			.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"default-machine\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(get("/api/admin/assets/" + otherId + "/access").header(HttpHeaders.AUTHORIZATION, auth))
			.andExpect(jsonPath("$.length()").value(0));
		mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
		mvc.perform(get("/api/admin/assets/" + id + "/access").header(HttpHeaders.AUTHORIZATION, auth))
			.andExpect(jsonPath("$[0].machineId").value(machine));
		String missing = "/api/admin/assets/" + UUID.randomUUID() + "/default";
		mvc.perform(put(missing).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
		mvc.perform(delete(missing).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
	}

}
