package dev.junyoung.omnia.runtime.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;
import dev.junyoung.omnia.runtime.StubInternalAgentConfig;
import dev.junyoung.omnia.agent.AgentStatus;
import dev.junyoung.omnia.agent.AgentType;
import dev.junyoung.omnia.agent.administration.AgentNotFoundException;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.agent.directory.AgentProfile;
import dev.junyoung.omnia.runtime.administration.command.AddScheduleCommand;
import dev.junyoung.omnia.runtime.administration.command.RegisterProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateProfileCommand;
import dev.junyoung.omnia.runtime.administration.command.UpdateScheduleCommand;
import dev.junyoung.omnia.runtime.administration.exception.DuplicateProfileException;
import dev.junyoung.omnia.runtime.administration.exception.ProfileNotFoundException;
import dev.junyoung.omnia.runtime.administration.exception.TriggerNotFoundException;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.ALL_DEPENDENCIES)
@Import({TestcontainersConfiguration.class, StubInternalAgentConfig.class})
@Transactional
@DisplayName("런타임 프로필·트리거 관리")
class RuntimeAdministrationTests {

	@Autowired
	RuntimeAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@MockitoBean
	AgentDirectory agents;

	private UUID internalAgent() {
		UUID id = UUID.randomUUID();
		when(agents.find(id)).thenReturn(
			Optional.of(new AgentProfile(id, "a", AgentType.INTERNAL, AgentStatus.ACTIVE, Set.of())));
		return id;
	}

	private RegisterProfileCommand register(UUID agentId, String name) {
		return new RegisterProfileCommand(agentId, name, "STUB", UUID.randomUUID(), UUID.randomUUID(), 20, 120,
			true);
	}

	@Test
	@DisplayName("프로필을 등록하고 에이전트별로 조회한다")
	void registersAndLists() {
		UUID agentId = internalAgent();
		UUID other = internalAgent();
		UUID id = administration.registerProfile(register(agentId, "기본"));
		administration.registerProfile(register(other, "다른 에이전트"));

		var list = administration.listProfiles(agentId);

		assertThat(list).singleElement().satisfies(p -> {
			assertThat(p.id()).isEqualTo(id);
			assertThat(p.name()).isEqualTo("기본");
			assertThat(p.kind()).isEqualTo("STUB");
			assertThat(p.maxItemsPerRun()).isEqualTo(20);
			assertThat(p.itemTimeoutSeconds()).isEqualTo(120);
			assertThat(p.enabled()).isTrue();
		});
		assertThat(administration.listProfiles(null)).extracting("id").contains(id);
	}

	@Test
	@DisplayName("없는 에이전트나 외부 에이전트에는 프로필을 만들 수 없다")
	void rejectsInvalidAgent() {
		UUID missing = UUID.randomUUID();
		when(agents.find(missing)).thenReturn(Optional.empty());
		UUID external = UUID.randomUUID();
		when(agents.find(external)).thenReturn(
			Optional.of(new AgentProfile(external, "e", AgentType.EXTERNAL, AgentStatus.ACTIVE, Set.of())));

		assertThatThrownBy(() -> administration.registerProfile(register(missing, "p")))
			.isInstanceOf(AgentNotFoundException.class);
		assertThatThrownBy(() -> administration.registerProfile(register(external, "p")))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("같은 에이전트에 같은 이름의 프로필은 만들 수 없다")
	void rejectsDuplicateName() {
		UUID agentId = internalAgent();
		administration.registerProfile(register(agentId, "중복"));

		assertThatThrownBy(() -> administration.registerProfile(register(agentId, "중복")))
			.isInstanceOf(DuplicateProfileException.class);
	}

	@Test
	@DisplayName("프로필을 수정하고 없는 프로필은 거부한다")
	void updatesProfile() {
		UUID agentId = internalAgent();
		UUID id = administration.registerProfile(register(agentId, "수정 전"));
		UUID model = UUID.randomUUID();

		administration.updateProfile(new UpdateProfileCommand(id, "수정 후", "STUB", model, UUID.randomUUID(), 5,
			30, false));

		assertThat(administration.listProfiles(agentId)).singleElement().satisfies(p -> {
			assertThat(p.name()).isEqualTo("수정 후");
			assertThat(p.llmModelId()).isEqualTo(model);
			assertThat(p.maxItemsPerRun()).isEqualTo(5);
			assertThat(p.enabled()).isFalse();
		});
		assertThatThrownBy(() -> administration.updateProfile(new UpdateProfileCommand(UUID.randomUUID(), "x",
			"STUB", model, UUID.randomUUID(), 5, 30, true))).isInstanceOf(ProfileNotFoundException.class);
	}

	@Test
	@DisplayName("프로필을 삭제하면 트리거도 함께 지워지고 실행 이력은 남는다")
	void deletesProfileWithTriggers() {
		UUID agentId = internalAgent();
		UUID profileId = administration.registerProfile(register(agentId, "삭제"));
		UUID triggerId = administration.addSchedule(new AddScheduleCommand(profileId, "0 0 3 * * *", "Asia/Seoul",
			true));
		jdbc.sql("INSERT INTO runtime.run (agent_id, profile_id, kind, trigger_type, status, finished_at) "
			+ "VALUES (?, ?, 'STUB', 'MANUAL', 'SUCCEEDED', now())").params(agentId, profileId).update();

		administration.deleteProfile(profileId);

		assertThat(jdbc.sql("SELECT count(*) FROM runtime.trigger WHERE id = ?").param(triggerId).query(Long.class)
			.single()).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM runtime.run WHERE profile_id = ?").param(profileId)
			.query(Long.class).single()).isEqualTo(1L);
		assertThatThrownBy(() -> administration.deleteProfile(profileId)).isInstanceOf(ProfileNotFoundException.class);
	}

	@Test
	@DisplayName("스케줄을 추가·조회·수정·삭제한다")
	void managesSchedule() {
		UUID profileId = administration.registerProfile(register(internalAgent(), "스케줄"));
		UUID triggerId = administration.addSchedule(new AddScheduleCommand(profileId, "0 0 3 * * *", "Asia/Seoul",
			true));

		assertThat(administration.listTriggers(profileId)).singleElement().satisfies(t -> {
			assertThat(t.id()).isEqualTo(triggerId);
			assertThat(t.type()).isEqualTo("SCHEDULE");
			assertThat(t.cron()).isEqualTo("0 0 3 * * *");
			assertThat(t.zone()).isEqualTo("Asia/Seoul");
			assertThat(t.enabled()).isTrue();
		});

		administration.updateSchedule(new UpdateScheduleCommand(triggerId, "0 */30 * * * *", "UTC", false));

		assertThat(administration.listTriggers(profileId)).singleElement().satisfies(t -> {
			assertThat(t.cron()).isEqualTo("0 */30 * * * *");
			assertThat(t.zone()).isEqualTo("UTC");
			assertThat(t.enabled()).isFalse();
		});

		administration.deleteTrigger(triggerId);

		assertThat(administration.listTriggers(profileId)).isEmpty();
		assertThatThrownBy(() -> administration.deleteTrigger(triggerId)).isInstanceOf(TriggerNotFoundException.class);
	}

	@Test
	@DisplayName("없는 프로필이나 트리거는 거부한다")
	void rejectsMissing() {
		UUID missing = UUID.randomUUID();

		assertThatThrownBy(() -> administration.addSchedule(new AddScheduleCommand(missing, "0 0 3 * * *", "UTC",
			true))).isInstanceOf(ProfileNotFoundException.class);
		assertThatThrownBy(() -> administration.listTriggers(missing)).isInstanceOf(ProfileNotFoundException.class);
		assertThatThrownBy(() -> administration.updateSchedule(new UpdateScheduleCommand(missing, "0 0 3 * * *",
			"UTC", true))).isInstanceOf(TriggerNotFoundException.class);
	}

	@Test
	@DisplayName("잘못된 값은 명령 생성 단계에서 거부한다")
	void validatesCommands() {
		UUID id = UUID.randomUUID();
		assertThatThrownBy(() -> new AddScheduleCommand(id, "not a cron", "UTC", true))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AddScheduleCommand(id, "0 0 3 * * *", "Nowhere/Land", true))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProfileCommand(id, " ", "STUB", id, id, 1, 1, true))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProfileCommand(id, "p", "STUB", id, id, 0, 1, true))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProfileCommand(id, "p", "STUB", id, id, 1, 0, true))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProfileCommand(id, "p", "STUB", null, id, 1, 1, true))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("지원하지 않는 kind의 프로필은 등록·수정할 수 없다")
	void rejectsUnsupportedKind() {
		UUID agentId = internalAgent();
		UUID id = administration.registerProfile(register(agentId, "kind 검증"));

		assertThatThrownBy(() -> administration.registerProfile(new RegisterProfileCommand(agentId, "다른 이름", "UNKNOWN",
			UUID.randomUUID(), UUID.randomUUID(), 1, 1, true))).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("UNKNOWN").hasMessageContaining("STUB");
		assertThatThrownBy(() -> administration.updateProfile(new UpdateProfileCommand(id, "kind 검증", "stub",
			UUID.randomUUID(), UUID.randomUUID(), 1, 1, true))).isInstanceOf(IllegalArgumentException.class);
	}
}
