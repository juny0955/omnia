package dev.junyoung.omnia.agent.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import dev.junyoung.omnia.agent.administration.AgentAdministration;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("에이전트 디렉터리 조회")
class AgentDirectoryTests {

	@Autowired
	AgentDirectory directory;

	@Autowired
	AgentAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("외부 에이전트의 이름과 유형, 상태, 권한을 돌려준다")
	void findsExternalAgent() {
		UUID agentId = administration.createAgent("dir-external", null,
			Set.of(Permission.INGESTION_SUBMIT, Permission.KNOWLEDGE_READ));

		AgentProfile profile = directory.find(agentId).orElseThrow();

		assertThat(profile.id()).isEqualTo(agentId);
		assertThat(profile.name()).isEqualTo("dir-external");
		assertThat(profile.type()).isEqualTo(AgentType.EXTERNAL);
		assertThat(profile.status()).isEqualTo(AgentStatus.ACTIVE);
		assertThat(profile.permissions())
			.containsExactlyInAnyOrder(Permission.INGESTION_SUBMIT, Permission.KNOWLEDGE_READ);
	}

	@Test
	@DisplayName("토큰이 없는 내부 에이전트도 찾는다")
	void findsInternalAgent() {
		UUID agentId = administration.createAgent(AgentType.INTERNAL, "dir-internal", null,
			Set.of(Permission.CURATION_PROCESS));

		AgentProfile profile = directory.find(agentId).orElseThrow();

		assertThat(profile.type()).isEqualTo(AgentType.INTERNAL);
		assertThat(profile.hasPermission(Permission.CURATION_PROCESS)).isTrue();
		assertThat(profile.hasPermission(Permission.KNOWLEDGE_READ)).isFalse();
	}

	@Test
	@DisplayName("비활성 에이전트는 활성이 아니라고 알려준다")
	void reportsDisabledAgent() {
		UUID agentId = administration.createAgent("dir-disabled", null, Set.of());
		jdbc.sql("update agent.agent set status = 'DISABLED' where id = :id").param("id", agentId).update();

		AgentProfile profile = directory.find(agentId).orElseThrow();

		assertThat(profile.status()).isEqualTo(AgentStatus.DISABLED);
		assertThat(profile.isActive()).isFalse();
	}

	@Test
	@DisplayName("권한이 없으면 권한 집합이 비어 있다")
	void emptyPermissions() {
		UUID agentId = administration.createAgent("dir-bare", null, Set.of());

		assertThat(directory.find(agentId).orElseThrow().permissions()).isEmpty();
	}

	@Test
	@DisplayName("알 수 없는 권한 값은 무시한다")
	void ignoresUnknownPermission() {
		UUID agentId = administration.createAgent("dir-unknown-perm", null, Set.of(Permission.INGESTION_SUBMIT));
		jdbc.sql("insert into agent.permission (agent_id, permission) values (:id, 'removed:permission')")
			.param("id", agentId).update();

		assertThat(directory.find(agentId).orElseThrow().permissions()).containsExactly(Permission.INGESTION_SUBMIT);
	}

	@Test
	@DisplayName("없는 에이전트는 빈 값이고 null id는 거부한다")
	void unknownAndNull() {
		assertThat(directory.find(UUID.randomUUID())).isEmpty();
		assertThatThrownBy(() -> directory.find(null)).isInstanceOf(IllegalArgumentException.class);
	}
}
