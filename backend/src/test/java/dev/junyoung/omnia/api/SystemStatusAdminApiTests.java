package dev.junyoung.omnia.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import dev.junyoung.omnia.crypto.SecretCipher;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("관리 API: 시스템 상태")
class SystemStatusAdminApiTests {

	@Autowired MockMvc mvc;
	@Autowired AdminTokenStore adminTokens;
	@MockitoBean SecretCipher cipher;

	@Test
	@DisplayName("인증 없이 시스템 상태를 조회하면 401")
	void requiresAdmin() throws Exception {
		mvc.perform(get("/api/admin/settings/system")).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("마스터 키 설정 여부만 반환한다")
	void reportsMasterKeyStatus() throws Exception {
		String auth = "Bearer " + adminTokens.issue().token();
		for (boolean configured : new boolean[] {true, false}) {
			when(cipher.isConfigured()).thenReturn(configured);
			mvc.perform(get("/api/admin/settings/system").header(HttpHeaders.AUTHORIZATION, auth))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"masterKeyConfigured\":" + configured + "}", true));
		}
	}
}
