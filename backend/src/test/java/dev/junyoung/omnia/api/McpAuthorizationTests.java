package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentAdministration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("MCP 엔드포인트 인가")
class McpAuthorizationTests {

	private static final String INITIALIZE = """
		{"jsonrpc":"2.0","id":1,"method":"initialize","params":{
		  "protocolVersion":"2025-06-18","capabilities":{},
		  "clientInfo":{"name":"test","version":"0"}}}
		""";

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore adminTokens;

	@Autowired
	AgentAdministration administration;

	@Test
	@DisplayName("토큰이 없으면 401")
	void rejectsRequestWithoutToken() throws Exception {
		initialize(null).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("발급되지 않은 에이전트 토큰은 401")
	void rejectsUnknownAgentToken() throws Exception {
		initialize("omn_unknown").andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("관리자 토큰은 403")
	void rejectsAdminToken() throws Exception {
		initialize(adminTokens.issue().token()).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("에이전트 토큰이면 MCP 초기화에 응답한다")
	void agentTokenInitializesMcp() throws Exception {
		initialize(issueAgentToken(Set.of(Permission.INGESTION_SUBMIT)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.protocolVersion").exists());
	}

	@Test
	@DisplayName("권한이 없는 에이전트도 입구는 통과한다")
	void agentWithoutPermissionsPassesEntrance() throws Exception {
		initialize(issueAgentToken(Set.of())).andExpect(status().isOk());
	}

	private ResultActions initialize(String token) throws Exception {
		var request = post("/mcp")
			.contentType(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
			.content(INITIALIZE);
		if (token != null) {
			request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
		return mvc.perform(request);
	}

	private String issueAgentToken(Set<Permission> permissions) {
		UUID agentId = administration.createAgent("mcp-" + UUID.randomUUID(), null, permissions);
		return administration.issueToken(agentId, null).token();
	}
}
