package dev.junyoung.omnia.runtime.internal.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.agent.Permission;

@DisplayName("내부 에이전트 구현 조회")
class InternalAgentsTests {

	static class Stub implements InternalAgent {

		private final String kind;

		Stub(String kind) {
			this.kind = kind;
		}

		@Override
		public String kind() {
			return kind;
		}

		@Override
		public Permission requiredPermission() {
			return Permission.CURATION_PROCESS;
		}

		@Override
		public boolean execute(AgentExecution execution) {
			return true;
		}
	}

	@Test
	@DisplayName("kind로 구현을 찾고 지원 여부와 목록을 알려 준다")
	void findsByKind() {
		Stub curator = new Stub("CURATOR");
		InternalAgents agents = new InternalAgents(List.of(curator, new Stub("ANALYST")));

		assertThat(agents.find("CURATOR")).containsSame(curator);
		assertThat(agents.find("UNKNOWN")).isEmpty();
		assertThat(agents.supports("ANALYST")).isTrue();
		assertThat(agents.supports("UNKNOWN")).isFalse();
		assertThat(agents.kinds()).containsExactly("ANALYST", "CURATOR");
	}

	@Test
	@DisplayName("kind는 대소문자를 구분한다")
	void kindIsCaseSensitive() {
		InternalAgents agents = new InternalAgents(List.of(new Stub("CURATOR")));

		assertThat(agents.supports("curator")).isFalse();
	}

	@Test
	@DisplayName("같은 kind의 구현이 둘이면 만들 때 실패한다")
	void rejectsDuplicateKind() {
		assertThatThrownBy(() -> new InternalAgents(List.of(new Stub("CURATOR"), new Stub("CURATOR"))))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("CURATOR").hasMessageContaining("Stub");
	}

	@Test
	@DisplayName("구현이 없으면 아무 kind도 지원하지 않는다")
	void emptyHasNoKinds() {
		InternalAgents agents = new InternalAgents(List.of());

		assertThat(agents.kinds()).isEmpty();
		assertThat(agents.supports("CURATOR")).isFalse();
	}
}
