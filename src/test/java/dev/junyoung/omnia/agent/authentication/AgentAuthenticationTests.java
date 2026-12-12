package dev.junyoung.omnia.agent.authentication;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.Permission;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("에이전트 토큰 인증")
class AgentAuthenticationTests {

	private static final String TOKEN = "omn_test-token";

	@Autowired
	AgentAuthentication authentication;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("유효한 토큰이면 에이전트와 권한을 반환한다")
	void authenticatesValidToken() {
		UUID agentId = agent("ACTIVE");
		credential(agentId, TOKEN, null, null);
		permission(agentId, "ingestion:submit");
		permission(agentId, "curation:process");

		AuthenticatedAgent result = authentication.authenticate(TOKEN).orElseThrow();

		assertThat(result.agentId()).isEqualTo(agentId);
		assertThat(result.permissions())
			.containsExactlyInAnyOrder(Permission.INGESTION_SUBMIT, Permission.CURATION_PROCESS);
	}

	@Test
	@DisplayName("만료 시각이 미래인 토큰은 통과한다")
	void acceptsTokenNotYetExpired() {
		UUID agentId = agent("ACTIVE");
		credential(agentId, TOKEN, OffsetDateTime.now().plusHours(1), null);

		assertThat(authentication.authenticate(TOKEN)).isPresent();
	}

	@Test
	@DisplayName("만료된 토큰은 거부한다")
	void rejectsExpiredToken() {
		UUID agentId = agent("ACTIVE");
		credential(agentId, TOKEN, OffsetDateTime.now().minusSeconds(1), null);

		assertThat(authentication.authenticate(TOKEN)).isEmpty();
	}

	@Test
	@DisplayName("폐기된 토큰은 거부한다")
	void rejectsRevokedToken() {
		UUID agentId = agent("ACTIVE");
		credential(agentId, TOKEN, null, OffsetDateTime.now().minusSeconds(1));

		assertThat(authentication.authenticate(TOKEN)).isEmpty();
	}

	@Test
	@DisplayName("비활성 에이전트의 토큰은 거부한다")
	void rejectsDisabledAgent() {
		UUID agentId = agent("DISABLED");
		credential(agentId, TOKEN, null, null);

		assertThat(authentication.authenticate(TOKEN)).isEmpty();
	}

	@Test
	@DisplayName("내부 에이전트에 자격 증명이 있어도 토큰 인증은 거부한다")
	void rejectsInternalAgentToken() {
		UUID agentId = jdbc.sql("insert into agent.agent (name, type) values (:name, 'INTERNAL') returning id")
			.param("name", "internal-" + UUID.randomUUID()).query(UUID.class).single();
		credential(agentId, TOKEN, null, null);

		assertThat(authentication.authenticate(TOKEN)).isEmpty();
	}

	@Test
	@DisplayName("등록되지 않은 토큰은 거부한다")
	void rejectsUnknownToken() {
		assertThat(authentication.authenticate("omn_unknown")).isEmpty();
	}

	@Test
	@DisplayName("비어 있거나 null인 토큰은 거부한다")
	void rejectsBlankOrNullToken() {
		assertThat(authentication.authenticate(null)).isEmpty();
		assertThat(authentication.authenticate("  ")).isEmpty();
	}

	@Test
	@DisplayName("알 수 없는 권한 값은 무시한다")
	void ignoresUnknownPermission() {
		UUID agentId = agent("ACTIVE");
		credential(agentId, TOKEN, null, null);
		permission(agentId, "ingestion:submit");
		permission(agentId, "removed:permission");

		AuthenticatedAgent result = authentication.authenticate(TOKEN).orElseThrow();

		assertThat(result.permissions()).containsExactly(Permission.INGESTION_SUBMIT);
	}

	private UUID agent(String status) {
		return jdbc.sql("insert into agent.agent (name, status) values (:name, :status) returning id")
			.param("name", "test-" + UUID.randomUUID())
			.param("status", status)
			.query(UUID.class)
			.single();
	}

	// 해시는 구현과 독립적으로 PG의 sha256으로 만든다.
	private void credential(UUID agentId, String rawToken, OffsetDateTime expiresAt, OffsetDateTime revokedAt) {
		jdbc.sql("""
				insert into agent.credential (agent_id, token_hash, expires_at, revoked_at)
				values (:agentId, encode(sha256(convert_to(:token, 'UTF8')), 'hex'),
				        cast(:expiresAt as timestamptz), cast(:revokedAt as timestamptz))
				""")
			.param("agentId", agentId)
			.param("token", rawToken)
			.param("expiresAt", expiresAt)
			.param("revokedAt", revokedAt)
			.update();
	}

	private void permission(UUID agentId, String permission) {
		jdbc.sql("insert into agent.permission (agent_id, permission) values (:agentId, :permission)")
			.param("agentId", agentId)
			.param("permission", permission)
			.update();
	}
}
