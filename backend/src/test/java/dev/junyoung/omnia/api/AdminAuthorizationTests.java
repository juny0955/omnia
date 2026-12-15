package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jayway.jsonpath.JsonPath;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.api.internal.admin.AdminToken;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AdminAuthorizationTests.Probe.class})
@Transactional
@DisplayName("관리자 토큰 인가")
class AdminAuthorizationTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration administration;

	@RestController
	static class Probe {

		@GetMapping("/api/admin/probe")
		String adminOnly() {
			return "admin";
		}

		@GetMapping("/agent-probe")
		@PreAuthorize("hasAuthority('ingestion:submit')")
		String agentOnly() {
			return "agent";
		}
	}

	@Test
	@DisplayName("로그인으로 받은 관리자 토큰으로 관리 경로에 접근한다")
	void adminTokenFromLoginAccessesAdminPath() throws Exception {
		String body = mvc.perform(post("/api/admin/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + TestcontainersConfiguration.ADMIN_PASSWORD + "\"}"))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		String token = JsonPath.read(body, "$.token");

		mvc.perform(get("/api/admin/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isOk())
			.andExpect(content().string("admin"));
	}

	@Test
	@DisplayName("토큰이 없으면 관리 경로는 401")
	void adminPathRequiresToken() throws Exception {
		mvc.perform(get("/api/admin/probe")).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("발급되지 않은 adm_ 토큰은 401")
	void rejectsUnknownAdminToken() throws Exception {
		mvc.perform(get("/api/admin/probe").header(HttpHeaders.AUTHORIZATION, "Bearer adm_unknown"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("에이전트 토큰으로 관리 경로에 접근하면 403")
	void agentTokenCannotAccessAdminPath() throws Exception {
		IssuedToken agent = issueAgentToken(Set.of(Permission.INGESTION_SUBMIT, Permission.CURATION_PROCESS));

		mvc.perform(get("/api/admin/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token()))
			.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("관리자 토큰으로 에이전트 권한이 필요한 경로에 접근하면 403")
	void adminTokenHasNoAgentPermissions() throws Exception {
		AdminToken admin = adminTokens.issue();

		mvc.perform(get("/agent-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.token()))
			.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("에이전트 토큰은 권한이 있는 에이전트 경로에서 통과한다")
	void agentTokenStillWorksOnAgentPath() throws Exception {
		IssuedToken agent = issueAgentToken(Set.of(Permission.INGESTION_SUBMIT));

		mvc.perform(get("/agent-probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token()))
			.andExpect(status().isOk());
	}

	private IssuedToken issueAgentToken(Set<Permission> permissions) {
		UUID agentId = administration.createAgent("probe-" + UUID.randomUUID(), null, permissions);
		return administration.issueToken(agentId, null);
	}
}
