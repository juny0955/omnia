package dev.junyoung.omnia.agent.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.authentication.AgentAuthentication;
import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("에이전트 등록과 토큰 발급")
class AgentAdministrationTests {

	@Autowired
	AgentAdministration administration;

	@Autowired
	AgentAuthentication authentication;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("에이전트를 만들면 ACTIVE 상태와 권한이 저장된다")
	void createsActiveAgentWithPermissions() {
		UUID agentId = administration.createAgent("vps-agent", "VPS 에이전트",
			Set.of(Permission.INGESTION_SUBMIT, Permission.CURATION_PROCESS));

		Map<String, Object> row = jdbc.sql("select name, description, status from agent.agent where id = :id")
			.param("id", agentId).query().singleRow();
		assertThat(row).containsEntry("name", "vps-agent")
			.containsEntry("description", "VPS 에이전트")
			.containsEntry("status", "ACTIVE");
		assertThat(permissionsOf(agentId)).containsExactlyInAnyOrder("ingestion:submit", "curation:process");
	}

	@Test
	@DisplayName("에이전트 목록은 이름 순으로 상태와 권한을 함께 돌려준다")
	void listsAgentsByNameWithPermissions() {
		UUID beta = administration.createAgent("list-beta", null, Set.of(Permission.KNOWLEDGE_READ));
		UUID alpha = administration.createAgent("list-alpha", "첫째",
			Set.of(Permission.INGESTION_SUBMIT, Permission.CURATION_PROCESS));
		UUID bare = administration.createAgent("list-bare", null, Set.of());

		List<AgentSummary> agents = administration.listAgents().stream()
			.filter(a -> a.name().startsWith("list-")).toList();

		assertThat(agents).extracting(AgentSummary::name).containsExactly("list-alpha", "list-bare", "list-beta");
		assertThat(agents).extracting(AgentSummary::id).containsExactly(alpha, bare, beta);
		assertThat(agents.get(0).description()).isEqualTo("첫째");
		assertThat(agents.get(0).status()).isEqualTo(AgentStatus.ACTIVE);
		assertThat(agents.get(0).permissions())
			.containsExactlyInAnyOrder(Permission.INGESTION_SUBMIT, Permission.CURATION_PROCESS);
		assertThat(agents.get(0).createdAt()).isNotNull();
		assertThat(agents.get(1).permissions()).isEmpty();
		assertThat(agents.get(2).description()).isNull();
		assertThat(agents.get(2).permissions()).containsExactly(Permission.KNOWLEDGE_READ);
	}

	@Test
	@DisplayName("비활성 에이전트는 DISABLED 상태로 나온다")
	void listsDisabledStatus() {
		UUID agentId = administration.createAgent("list-disabled", null, Set.of());
		jdbc.sql("update agent.agent set status = 'DISABLED' where id = :id").param("id", agentId).update();

		assertThat(administration.listAgents()).filteredOn(a -> a.id().equals(agentId))
			.singleElement().extracting(AgentSummary::status).isEqualTo(AgentStatus.DISABLED);
	}

	@Test
	@DisplayName("권한 없이도 에이전트를 만들 수 있다")
	void createsAgentWithoutPermissions() {
		UUID agentId = administration.createAgent("viewer", null, Set.of());

		assertThat(permissionsOf(agentId)).isEmpty();
	}

	@Test
	@DisplayName("유형을 주지 않으면 외부 에이전트로 만들어진다")
	void defaultsToExternal() {
		UUID agentId = administration.createAgent("default-type", null, Set.of());

		assertThat(typeOf(agentId)).isEqualTo("EXTERNAL");
	}

	@Test
	@DisplayName("내부 에이전트를 만들면 유형과 권한이 저장된다")
	void createsInternalAgent() {
		UUID agentId = administration.createAgent(AgentType.INTERNAL, "curator-internal", null,
			Set.of(Permission.CURATION_PROCESS));

		assertThat(typeOf(agentId)).isEqualTo("INTERNAL");
		assertThat(permissionsOf(agentId)).containsExactly("curation:process");
	}

	@Test
	@DisplayName("에이전트 유형이 null이면 거부한다")
	void rejectsNullType() {
		assertThatThrownBy(() -> administration.createAgent(null, "no-type", null, Set.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("목록에 에이전트 유형이 포함된다")
	void listsAgentType() {
		UUID internal = administration.createAgent(AgentType.INTERNAL, "type-list-internal", null, Set.of());
		UUID external = administration.createAgent("type-list-external", null, Set.of());

		var agents = administration.listAgents();

		assertThat(agents).filteredOn(a -> a.id().equals(internal)).singleElement()
			.extracting(AgentSummary::type).isEqualTo(AgentType.INTERNAL);
		assertThat(agents).filteredOn(a -> a.id().equals(external)).singleElement()
			.extracting(AgentSummary::type).isEqualTo(AgentType.EXTERNAL);
	}

	@Test
	@DisplayName("내부 에이전트에는 토큰을 발급하지 않고 자격 증명도 남기지 않는다")
	void doesNotIssueTokenToInternalAgent() {
		UUID agentId = administration.createAgent(AgentType.INTERNAL, "no-token-internal", null, Set.of());

		assertThatThrownBy(() -> administration.issueToken(agentId, null))
			.isInstanceOf(InternalAgentTokenException.class);
		int credentials = jdbc.sql("select count(*) from agent.credential where agent_id = :id")
			.param("id", agentId).query(Integer.class).single();
		assertThat(credentials).isZero();
	}

	@Test
	@DisplayName("이름이 비었거나 100자를 넘으면 거부한다")
	void rejectsInvalidName() {
		assertThatThrownBy(() -> administration.createAgent(" ", null, Set.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> administration.createAgent(null, null, Set.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> administration.createAgent("a".repeat(101), null, Set.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("같은 이름의 에이전트는 만들 수 없다")
	void rejectsDuplicateName() {
		administration.createAgent("vps-agent", null, Set.of());

		assertThatThrownBy(() -> administration.createAgent("vps-agent", null, Set.of()))
			.isInstanceOf(DuplicateAgentNameException.class);
	}

	@Test
	@DisplayName("발급한 토큰으로 인증할 수 있다")
	void issuedTokenAuthenticates() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of(Permission.INGESTION_SUBMIT));

		IssuedToken issued = administration.issueToken(agentId, null);

		AuthenticatedAgent result = authentication.authenticate(issued.token()).orElseThrow();
		assertThat(result.agentId()).isEqualTo(agentId);
		assertThat(result.permissions()).containsExactly(Permission.INGESTION_SUBMIT);
	}

	@Test
	@DisplayName("DB에는 평문이 아닌 해시만 저장된다")
	void storesOnlyHash() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());

		IssuedToken issued = administration.issueToken(agentId, null);

		Map<String, Object> row = jdbc.sql("""
				select token_hash, token_hash = encode(sha256(convert_to(:token, 'UTF8')), 'hex') as hashed
				from agent.credential where id = :id
				""")
			.param("token", issued.token()).param("id", issued.credentialId()).query().singleRow();
		assertThat(row.get("token_hash")).isNotEqualTo(issued.token());
		assertThat(row.get("hashed")).isEqualTo(true);
		assertThat(issued.token()).startsWith("omn_");
		assertThat(issued.toString()).doesNotContain(issued.token());
	}

	@Test
	@DisplayName("ttl을 주면 만료 시각이 설정되고 없으면 만료가 없다")
	void setsExpiryOnlyWhenTtlGiven() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());

		IssuedToken limited = administration.issueToken(agentId, Duration.ofHours(1));
		IssuedToken unlimited = administration.issueToken(agentId, null);

		assertThat(expiresInFuture(limited.credentialId())).isTrue();
		assertThat(jdbc.sql("select expires_at is null from agent.credential where id = :id")
			.param("id", unlimited.credentialId()).query(Boolean.class).single()).isTrue();
	}

	@Test
	@DisplayName("토큰을 여러 개 발급해도 서로 다르고 모두 유효하다")
	void issuesIndependentTokens() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());

		IssuedToken first = administration.issueToken(agentId, null);
		IssuedToken second = administration.issueToken(agentId, null);

		assertThat(first.token()).isNotEqualTo(second.token());
		assertThat(authentication.authenticate(first.token())).isPresent();
		assertThat(authentication.authenticate(second.token())).isPresent();
	}

	@Test
	@DisplayName("폐기한 토큰만 인증에 실패한다")
	void revokesOnlyTargetToken() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());
		IssuedToken old = administration.issueToken(agentId, null);
		IssuedToken fresh = administration.issueToken(agentId, null);

		administration.revokeToken(old.credentialId());

		assertThat(authentication.authenticate(old.token())).isEmpty();
		assertThat(authentication.authenticate(fresh.token())).isPresent();
	}

	@Test
	@DisplayName("이미 폐기한 토큰을 다시 폐기해도 오류가 없다")
	void revokeIsIdempotent() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());
		IssuedToken issued = administration.issueToken(agentId, null);

		administration.revokeToken(issued.credentialId());
		administration.revokeToken(issued.credentialId());

		assertThat(authentication.authenticate(issued.token())).isEmpty();
	}

	@Test
	@DisplayName("0 이하의 ttl은 거부한다")
	void rejectsNonPositiveTtl() {
		UUID agentId = administration.createAgent("vps-agent", null, Set.of());

		assertThatThrownBy(() -> administration.issueToken(agentId, Duration.ZERO))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> administration.issueToken(agentId, Duration.ofSeconds(-1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("없는 에이전트나 토큰은 거부한다")
	void rejectsUnknownTargets() {
		assertThatThrownBy(() -> administration.issueToken(UUID.randomUUID(), null))
			.isInstanceOf(AgentNotFoundException.class);
		assertThatThrownBy(() -> administration.revokeToken(UUID.randomUUID()))
			.isInstanceOf(CredentialNotFoundException.class);
	}

	private List<String> permissionsOf(UUID agentId) {
		return jdbc.sql("select permission from agent.permission where agent_id = :id")
			.param("id", agentId).query(String.class).list();
	}

	private boolean expiresInFuture(UUID credentialId) {
		return jdbc.sql("select expires_at > now() from agent.credential where id = :id")
			.param("id", credentialId).query(Boolean.class).single();
	}

	private String typeOf(UUID agentId) {
		return jdbc.sql("select type from agent.agent where id = :id").param("id", agentId)
			.query(String.class).single();
	}
}
