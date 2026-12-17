package dev.junyoung.omnia.decision;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.convention.TestBean;
import dev.junyoung.omnia.crypto.SecretCipher;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;

@SpringBootTest(properties = {"omnia.llm.master-key=", "omnia.decision.jev.api-key="})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("마스터 키 없는 판단 설정")
class DecisionSettingsMissingMasterKeyTests {
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@TestBean SecretCipher secretCipher;
	static SecretCipher secretCipher() { return new SecretCipher(""); }

	@Test
	@DisplayName("빈 키와 지정하지 않은 값은 기본 출처를 반환한다")
	void defaults() throws Exception {
		mvc.perform(get("/api/admin/settings/decision").header("Authorization", "Bearer " + tokens.issue().token()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.jevApiKey.configured").value(false))
			.andExpect(jsonPath("$.jevApiKey.source").value("DEFAULT"))
			.andExpect(jsonPath("$.jevModel.value").value("jev-1.14.0"))
			.andExpect(jsonPath("$.jevModel.source").value("DEFAULT"))
			.andExpect(jsonPath("$.jevTimeoutSeconds.value").value(5))
			.andExpect(jsonPath("$.toolCallsPerMinute.value").value(30));
	}

	@Test
	@DisplayName("키 없이 판단 모델을 켜면 거부한다")
	void rejectsEnableWithoutKey() throws Exception {
		mvc.perform(patch("/api/admin/settings/decision").header("Authorization", "Bearer " + tokens.issue().token())
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Jev API 키를 먼저 설정해야 합니다"));
	}

	@Test
	@DisplayName("마스터 키 없이 Jev 키를 저장하면 503을 반환한다")
	void missingMasterKey() throws Exception {
		mvc.perform(patch("/api/admin/settings/decision").header("Authorization", "Bearer " + tokens.issue().token())
			.contentType(MediaType.APPLICATION_JSON).content("{\"jevApiKey\":\"secret\"}"))
			.andExpect(status().isServiceUnavailable());
	}
}
