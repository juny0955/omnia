package dev.junyoung.omnia.curation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.curation.internal.model.SystemAgent;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("큐레이션 시스템 에이전트 마이그레이션")
class SystemAgentMigrationTests {

	private static final String SCRIPT = "db/migration/agent/V20261216_02__add_curation_system_agent.sql";

	@Autowired
	AgentDirectory agents;

	@Autowired
	JdbcClient jdbc;

	@Test
	@DisplayName("고정 id의 활성 내부 에이전트가 curation:process 권한과 함께 있다")
	void systemAgentExists() {
		AgentProfile agent = agents.find(SystemAgent.ID).orElseThrow();

		assertThat(agent.type()).isEqualTo(AgentType.INTERNAL);
		assertThat(agent.status()).isEqualTo(AgentStatus.ACTIVE);
		assertThat(agent.permissions()).containsExactly(Permission.CURATION_PROCESS);
	}

	@Test
	@DisplayName("같은 이름의 에이전트가 이미 있어도 이름을 달리해 만들어 실패하지 않는다")
	void survivesNameConflict() throws Exception {
		jdbc.sql("DELETE FROM agent.permission WHERE agent_id = ?").param(SystemAgent.ID).update();
		jdbc.sql("DELETE FROM agent.agent WHERE id = ?").param(SystemAgent.ID).update();
		jdbc.sql("INSERT INTO agent.agent (id, name, type) VALUES (?, 'omnia-curator', 'EXTERNAL')")
			.param(UUID.randomUUID()).update();

		jdbc.sql(new ClassPathResource(SCRIPT).getContentAsString(StandardCharsets.UTF_8)).update();

		List<String> names = jdbc.sql("SELECT name FROM agent.agent WHERE id = ?").param(SystemAgent.ID)
			.query(String.class).list();
		assertThat(names).singleElement().asString().startsWith("omnia-curator-");
		assertThat(agents.find(SystemAgent.ID).orElseThrow().hasPermission(Permission.CURATION_PROCESS)).isTrue();
	}

	@Test
	@DisplayName("마이그레이션을 다시 실행해도 이미 있는 시스템 에이전트를 바꾸지 않는다")
	void idempotent() throws Exception {
		jdbc.sql(new ClassPathResource(SCRIPT).getContentAsString(StandardCharsets.UTF_8)).update();

		assertThat(jdbc.sql("SELECT count(*) FROM agent.agent WHERE id = ?").param(SystemAgent.ID)
			.query(Integer.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT count(*) FROM agent.permission WHERE agent_id = ?").param(SystemAgent.ID)
			.query(Integer.class).single()).isEqualTo(1);
	}
}
