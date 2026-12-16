package dev.junyoung.omnia.curation.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("큐레이션 설정 관리")
class CurationAdministrationTests {

	@Autowired
	CurationAdministration administration;

	@MockitoBean
	AgentDirectory agents;

	private UUID agent(AgentType type, AgentStatus status, Set<Permission> permissions) {
		UUID id = UUID.randomUUID();
		when(agents.find(id)).thenReturn(Optional.of(new AgentProfile(id, "a", type, status, permissions)));
		return id;
	}

	private static UpdateSettingCommand builtin(UUID modelId, String cron) {
		return new UpdateSettingCommand(true, modelId, null, cron, "UTC", 5, 60);
	}

	private static UpdateSettingCommand external(UUID agentId) {
		return new UpdateSettingCommand(true, null, agentId, null, "UTC", 5, 60);
	}

	@Test
	@DisplayName("처음에는 꺼져 있고 크론 없이 기본값이 채워져 있다")
	void defaults() {
		CurationSetting setting = administration.getSetting();

		assertThat(setting.enabled()).isFalse();
		assertThat(setting.llmModelId()).isNull();
		assertThat(setting.agentId()).isNull();
		assertThat(setting.cron()).isNull();
		assertThat(setting.zone()).isEqualTo("Asia/Seoul");
		assertThat(setting.maxItemsPerRun()).isEqualTo(10);
		assertThat(setting.itemTimeoutSeconds()).isEqualTo(300);
	}

	@Test
	@DisplayName("내장 실행 설정을 저장하고 다시 읽는다")
	void savesBuiltin() {
		UUID modelId = UUID.randomUUID();

		administration.updateSetting(builtin(modelId, "0 0 3 * * *"));

		CurationSetting setting = administration.getSetting();
		assertThat(setting.enabled()).isTrue();
		assertThat(setting.llmModelId()).isEqualTo(modelId);
		assertThat(setting.agentId()).isNull();
		assertThat(setting.cron()).isEqualTo("0 0 3 * * *");
		assertThat(setting.zone()).isEqualTo("UTC");
		assertThat(setting.maxItemsPerRun()).isEqualTo(5);
		assertThat(setting.itemTimeoutSeconds()).isEqualTo(60);
	}

	@Test
	@DisplayName("크론이 없어도 켤 수 있다")
	void enablesWithoutCron() {
		administration.updateSetting(builtin(UUID.randomUUID(), null));

		assertThat(administration.getSetting().enabled()).isTrue();
		assertThat(administration.getSetting().cron()).isNull();
	}

	@Test
	@DisplayName("켜려면 모델이나 외부 에이전트가 있어야 하지만 끈 상태는 비워 둘 수 있다")
	void enablingNeedsExecutor() {
		assertThatThrownBy(() -> new UpdateSettingCommand(true, null, null, null, "UTC", 1, 1))
			.isInstanceOf(IllegalArgumentException.class);

		administration.updateSetting(new UpdateSettingCommand(false, null, null, null, "UTC", 1, 1));
		assertThat(administration.getSetting().enabled()).isFalse();
	}

	@Test
	@DisplayName("잘못된 크론식·시간대·제한 값은 거부한다")
	void rejectsInvalidValues() {
		assertThatThrownBy(() -> new UpdateSettingCommand(false, null, null, "not a cron", "UTC", 1, 1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateSettingCommand(false, null, null, " ", "UTC", 1, 1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateSettingCommand(false, null, null, null, "Nowhere/Land", 1, 1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateSettingCommand(false, null, null, null, " ", 1, 1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateSettingCommand(false, null, null, null, "UTC", 0, 1))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new UpdateSettingCommand(false, null, null, null, "UTC", 1, 0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("존재하고 활성이며 외부이고 curation:process 권한이 있는 에이전트를 고를 수 있다")
	void savesExternalAgent() {
		UUID agentId = agent(AgentType.EXTERNAL, AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));

		administration.updateSetting(external(agentId));

		assertThat(administration.getSetting().agentId()).isEqualTo(agentId);
	}

	@Test
	@DisplayName("없거나 내부이거나 비활성이거나 권한이 없는 에이전트는 고를 수 없다")
	void rejectsUnusableAgent() {
		UUID missing = UUID.randomUUID();
		when(agents.find(missing)).thenReturn(Optional.empty());
		UUID internal = agent(AgentType.INTERNAL, AgentStatus.ACTIVE, Set.of(Permission.CURATION_PROCESS));
		UUID disabled = agent(AgentType.EXTERNAL, AgentStatus.DISABLED, Set.of(Permission.CURATION_PROCESS));
		UUID noPermission = agent(AgentType.EXTERNAL, AgentStatus.ACTIVE, Set.of(Permission.KNOWLEDGE_READ));

		assertThatThrownBy(() -> administration.updateSetting(external(missing)))
			.isInstanceOf(AgentNotFoundException.class);
		assertThatThrownBy(() -> administration.updateSetting(external(internal)))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("external");
		assertThatThrownBy(() -> administration.updateSetting(external(disabled)))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("active");
		assertThatThrownBy(() -> administration.updateSetting(external(noPermission)))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("curation:process");

		assertThat(administration.getSetting().agentId()).isNull();
	}
}
