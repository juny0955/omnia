package dev.junyoung.omnia.api.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import dev.junyoung.omnia.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("관리자 로그인")
class AdminLoginTests {

	private static final AtomicInteger CLIENTS = new AtomicInteger();

	@Autowired
	MockMvc mvc;

	@Autowired
	AdminTokenStore tokenStore;

	// 잠금 상태는 컨텍스트 안에서 공유되므로 테스트마다 다른 클라이언트 주소를 쓴다.
	private final RequestPostProcessor client = request -> {
		request.setRemoteAddr("10.0.0." + CLIENTS.incrementAndGet());
		return request;
	};

	@Test
	@DisplayName("올바른 비밀번호면 인증 없이도 관리자 토큰을 받는다")
	void issuesTokenForCorrectPassword() throws Exception {
		String body = login(TestcontainersConfiguration.ADMIN_PASSWORD)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.token").value(org.hamcrest.Matchers.startsWith("adm_")))
			.andExpect(jsonPath("$.expiresAt").exists())
			.andReturn().getResponse().getContentAsString();

		String token = body.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");
		assertThat(tokenStore.isValid(token)).isTrue();
	}

	@Test
	@DisplayName("틀린 비밀번호면 401")
	void rejectsWrongPassword() throws Exception {
		login("wrong").andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("비밀번호가 없는 요청은 401")
	void rejectsMissingPassword() throws Exception {
		mvc.perform(post("/api/admin/login").with(client).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("본문이 없으면 400")
	void rejectsMissingBody() throws Exception {
		mvc.perform(post("/api/admin/login").with(client).contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("연속 실패가 한도에 닿으면 429와 Retry-After를 반환하고 올바른 비밀번호도 거부한다")
	void locksAfterRepeatedFailures() throws Exception {
		RequestPostProcessor sameClient = request -> {
			request.setRemoteAddr("10.9.9.9");
			return request;
		};
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
			login("wrong", sameClient).andExpect(status().isUnauthorized());
		}

		login(TestcontainersConfiguration.ADMIN_PASSWORD, sameClient)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"));
	}

	@Test
	@DisplayName("다른 클라이언트는 잠금의 영향을 받지 않는다")
	void lockDoesNotAffectOtherClients() throws Exception {
		RequestPostProcessor attacker = request -> {
			request.setRemoteAddr("10.8.8.8");
			return request;
		};
		for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
			login("wrong", attacker);
		}

		login(TestcontainersConfiguration.ADMIN_PASSWORD).andExpect(status().isOk());
	}

	@Test
	@DisplayName("로그인 외의 관리 경로는 인증이 필요하다")
	void otherAdminPathsRequireAuthentication() throws Exception {
		mvc.perform(post("/api/admin/agents").with(client)).andExpect(status().isUnauthorized());
	}

	private ResultActions login(String password) throws Exception {
		return login(password, client);
	}

	private ResultActions login(String password, RequestPostProcessor processor) throws Exception {
		return mvc.perform(post("/api/admin/login")
			.with(processor)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"" + password + "\"}"));
	}
}
