package dev.junyoung.omnia.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest(properties = {"omnia.llm.timeout=45s", "omnia.llm.max-retries=2"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("관리 API LLM 설정")
class LlmSettingsAdminApiTests {
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;

	private String auth() { return "Bearer " + tokens.issue().token(); }

	private void update(String json, int status) throws Exception {
		mvc.perform(patch("/api/admin/settings/llm").header(HttpHeaders.AUTHORIZATION, auth())
			.contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().is(status));
	}

	@Test
	@DisplayName("DB 값과 설정 파일의 우선순위와 해제 후 값을 돌려준다")
	void appliesAndClearsOverrides() throws Exception {
		update("{\"timeoutSeconds\":90,\"maxRetries\":0}", 204);
		mvc.perform(get("/api/admin/settings/llm").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(status().isOk()).andExpect(jsonPath("$.timeoutSeconds.value").value(90))
			.andExpect(jsonPath("$.timeoutSeconds.source").value("DATABASE"))
			.andExpect(jsonPath("$.timeoutSeconds.fallbackValue").value(45))
			.andExpect(jsonPath("$.timeoutSeconds.fallbackSource").value("CONFIGURATION"))
			.andExpect(jsonPath("$.maxRetries.value").value(0));
		update("{\"clear\":[\"timeoutSeconds\",\"maxRetries\"]}", 204);
		mvc.perform(get("/api/admin/settings/llm").header(HttpHeaders.AUTHORIZATION, auth()))
			.andExpect(jsonPath("$.timeoutSeconds.value").value(45))
			.andExpect(jsonPath("$.timeoutSeconds.source").value("CONFIGURATION"))
			.andExpect(jsonPath("$.maxRetries.value").value(2));
	}

	@Test
	@DisplayName("범위와 필드가 잘못되면 거부한다")
	void rejectsInvalidUpdates() throws Exception {
		for (String body : new String[] {"{\"timeoutSeconds\":9}", "{\"timeoutSeconds\":1801}",
			"{\"maxRetries\":-1}", "{\"maxRetries\":6}", "{\"unknown\":1}",
			"{\"clear\":[\"unknown\"]}", "{\"maxRetries\":1,\"clear\":[\"maxRetries\"]}"}) {
			update(body, 400);
		}
	}

	@Test
	@DisplayName("관리자 인증이 필요하다")
	void requiresAuthentication() throws Exception {
		mvc.perform(get("/api/admin/settings/llm")).andExpect(status().isUnauthorized());
		mvc.perform(patch("/api/admin/settings/llm").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}
}
