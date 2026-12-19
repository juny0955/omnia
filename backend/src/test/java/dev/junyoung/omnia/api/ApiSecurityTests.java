package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.agent.administration.IssuedToken;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, ApiSecurityTests.Probe.class})
@Transactional
@DisplayName("API 토큰 인증과 인가")
class ApiSecurityTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	AgentAdministration administration;

	@RestController
	static class Probe {

		@GetMapping("/probe")
		String whoAmI(@AuthenticationPrincipal AuthenticatedAgent agent) {
			return agent.agentId().toString();
		}

		@GetMapping("/probe/submit")
		@PreAuthorize("hasAuthority('ingestion:submit')")
		String submitOnly() {
			return "ok";
		}
	}

	@Test
	@DisplayName("대시보드 화면은 토큰 없이 접근한다")
	void dashboardPathsArePublic() throws Exception {
		String[] paths = {
			"/", "/index.html", "/projects", "/projects/123", "/inbox", "/curation",
			"/knowledge", "/knowledge/123", "/tags", "/registry", "/machines", "/agents",
			"/runtime", "/executions", "/models", "/monitoring", "/settings", "/memory"
		};
		for (String path : paths) {
			mvc.perform(get(path)).andExpect(status().is(org.hamcrest.Matchers.not(401)));
		}
	}

	@Test
	@DisplayName("토큰이 없으면 401")
	void rejectsMissingToken() throws Exception {
		mvc.perform(get("/probe")).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("등록되지 않은 토큰이면 401")
	void rejectsUnknownToken() throws Exception {
		mvc.perform(get("/probe").header(HttpHeaders.AUTHORIZATION, "Bearer omn_unknown"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("Bearer가 아닌 스킴이면 401")
	void rejectsOtherScheme() throws Exception {
		IssuedToken issued = issue(Set.of());

		mvc.perform(get("/probe").header(HttpHeaders.AUTHORIZATION, "Basic " + issued.token()))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("유효한 토큰이면 에이전트로 식별된다")
	void identifiesAgent() throws Exception {
		UUID agentId = administration.createAgent("probe-" + UUID.randomUUID(), null, Set.of());
		IssuedToken issued = administration.issueToken(agentId, null);

		mvc.perform(get("/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + issued.token()))
			.andExpect(status().isOk())
			.andExpect(content().string(agentId.toString()));
	}

	@Test
	@DisplayName("권한이 있으면 보호된 경로에 접근한다")
	void allowsWithPermission() throws Exception {
		IssuedToken issued = issue(Set.of(Permission.INGESTION_SUBMIT));

		mvc.perform(get("/probe/submit").header(HttpHeaders.AUTHORIZATION, "Bearer " + issued.token()))
			.andExpect(status().isOk());
	}

	@Test
	@DisplayName("권한이 없으면 403")
	void forbidsWithoutPermission() throws Exception {
		IssuedToken issued = issue(Set.of(Permission.CURATION_PROCESS));

		mvc.perform(get("/probe/submit").header(HttpHeaders.AUTHORIZATION, "Bearer " + issued.token()))
			.andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("폐기된 토큰이면 401")
	void rejectsRevokedToken() throws Exception {
		IssuedToken issued = issue(Set.of());
		administration.revokeToken(issued.credentialId());

		mvc.perform(get("/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + issued.token()))
			.andExpect(status().isUnauthorized());
	}

	private IssuedToken issue(Set<Permission> permissions) {
		UUID agentId = administration.createAgent("probe-" + UUID.randomUUID(), null, permissions);
		return administration.issueToken(agentId, null);
	}
}
