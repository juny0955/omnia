package dev.junyoung.omnia.decision;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.decision.settings.DecisionSettingsAdministration;

@SpringBootTest(properties = {"omnia.llm.master-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "omnia.decision.jev.api-key="})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("Jev 키 없는 판단 설정")
class DecisionSettingsWithoutJevKeyTests {
	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore tokens;
	@Autowired DecisionSettingsAdministration administration;

	@AfterEach void reset() { administration.update(java.util.Map.of("clear", java.util.List.of("enabled", "jevApiKey"))); }

	@Test
	@DisplayName("켜진 상태에서 유효한 키를 없앨 수 없다")
	void rejectsClearingLastKey() throws Exception {
		String auth = "Bearer " + tokens.issue().token();
		mvc.perform(patch("/api/admin/settings/decision").header("Authorization", auth)
			.contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"jevApiKey\":\"secret\"}"))
			.andExpect(status().isNoContent());
		mvc.perform(patch("/api/admin/settings/decision").header("Authorization", auth)
			.contentType(MediaType.APPLICATION_JSON).content("{\"clear\":[\"jevApiKey\"]}"))
			.andExpect(status().isBadRequest());
	}
}
