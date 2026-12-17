package dev.junyoung.omnia.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.decision.settings.DecisionSettings;
import dev.junyoung.omnia.decision.settings.DecisionSettingsAdministration;
import dev.junyoung.omnia.mcp.internal.decision.DecisionRateLimiter;

@SpringBootTest(properties = {
	"omnia.llm.master-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
	"omnia.decision.jev.api-key=config-secret", "omnia.decision.jev.model=config-model",
	"omnia.decision.jev.timeout=7s", "omnia.mcp.decision.calls-per-minute=4"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("판단 설정 관리 API")
class DecisionSettingsApiTests {
	private static final String PATH = "/api/admin/settings/decision";
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired DecisionSettingsAdministration administration;
	@Autowired DecisionSettings settings;
	@Autowired DecisionRateLimiter limiter;
	@Autowired TransactionTemplate tx;
	@Autowired JdbcClient jdbc;

	private String auth() { return "Bearer " + tokens.issue().token(); }
	@AfterEach void reset() { administration.update(Map.of("clear", java.util.List.of("enabled", "jevApiKey", "jevModel", "jevTimeoutSeconds", "toolCallsPerMinute"))); }

	@Test
	@DisplayName("인증하지 않은 요청을 거부한다")
	void requiresAuthentication() throws Exception {
		mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
		mvc.perform(patch(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("설정의 우선순위와 재정의 해제를 반환하고 키는 숨긴다")
	void overridesAndFallback() throws Exception {
		String auth = auth();
		mvc.perform(get(PATH).header("Authorization", auth))
			.andExpect(jsonPath("$.enabled.value").value(false))
			.andExpect(jsonPath("$.enabled.source").value("DEFAULT"))
			.andExpect(jsonPath("$.enabled.fallbackValue").value(false))
			.andExpect(jsonPath("$.enabled.fallbackSource").value("DEFAULT"))
			.andExpect(jsonPath("$.jevApiKey.source").value("CONFIGURATION"))
			.andExpect(jsonPath("$.jevModel.value").value("config-model"))
			.andExpect(jsonPath("$.jevTimeoutSeconds.source").value("CONFIGURATION"))
			.andExpect(jsonPath("$.toolCallsPerMinute.value").value(4));
		mvc.perform(patch(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\":true,\"jevApiKey\":\"db-secret\",\"jevModel\":\"db-model\",\"jevTimeoutSeconds\":9,\"toolCallsPerMinute\":1}"))
			.andExpect(status().isNoContent());
		String response = mvc.perform(get(PATH).header("Authorization", auth)).andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled.value").value(true))
			.andExpect(jsonPath("$.enabled.source").value("DATABASE"))
			.andExpect(jsonPath("$.jevApiKey.source").value("DATABASE"))
			.andExpect(jsonPath("$.jevApiKey.fallbackConfigured").value(true))
			.andExpect(jsonPath("$.jevModel.value").value("db-model"))
			.andExpect(jsonPath("$.jevModel.fallbackValue").value("config-model"))
			.andReturn().getResponse().getContentAsString();
		assertThat(response).doesNotContain("db-secret", "config-secret");
		byte[] storedKey = jdbc.sql("select jev_api_key from decision.setting where id = true").query(byte[].class).single();
		assertThat(new String(storedKey, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("db-secret");
		UUID agent = UUID.randomUUID();
		assertThat(limiter.acquire(agent)).isZero();
		assertThat(limiter.acquire(agent)).isPositive();
		mvc.perform(patch(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
			.content("{\"clear\":[\"enabled\",\"jevApiKey\",\"jevModel\",\"jevTimeoutSeconds\",\"toolCallsPerMinute\"]}"))
			.andExpect(status().isNoContent());
		mvc.perform(get(PATH).header("Authorization", auth))
			.andExpect(jsonPath("$.enabled.value").value(false))
			.andExpect(jsonPath("$.enabled.source").value("DEFAULT"))
			.andExpect(jsonPath("$.jevModel.value").value("config-model"))
			.andExpect(jsonPath("$.jevModel.source").value("CONFIGURATION"));
		assertThat(settings.toolCallsPerMinute()).isEqualTo(4);
	}

	@Test
	@DisplayName("범위와 알 수 없는 항목 및 중복 변경을 거부한다")
	void rejectsInvalidChanges() throws Exception {
		String auth = auth();
		for (String body : new String[] {"{\"jevModel\":\" \"}", "{\"jevModel\":\"" + "a".repeat(101) + "\"}",
			"{\"jevTimeoutSeconds\":0}", "{\"jevTimeoutSeconds\":61}", "{\"toolCallsPerMinute\":0}",
			"{\"toolCallsPerMinute\":601}", "{\"unknown\":1}", "{\"clear\":[\"unknown\"]}",
			"{\"jevModel\":\"m\",\"clear\":[\"jevModel\"]}", "{\"enabled\":null}", "{\"enabled\":true,\"clear\":[\"enabled\"]}"}) {
			mvc.perform(patch(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isBadRequest());
		}
	}

	@Test
	@DisplayName("커밋 뒤에만 변경이 적용되고 롤백하면 유지된다")
	void appliesAfterCommit() {
		tx.executeWithoutResult(status -> {
			administration.update(Map.of("toolCallsPerMinute", 2, "enabled", true));
			assertThat(settings.enabled()).isFalse();
			assertThat(settings.toolCallsPerMinute()).isEqualTo(4);
		});
		assertThat(settings.toolCallsPerMinute()).isEqualTo(2);
		assertThat(settings.enabled()).isTrue();
		tx.executeWithoutResult(status -> {
			administration.update(Map.of("toolCallsPerMinute", 3, "enabled", false));
			status.setRollbackOnly();
		});
		assertThat(settings.toolCallsPerMinute()).isEqualTo(2);
		assertThat(settings.enabled()).isTrue();
	}
}
