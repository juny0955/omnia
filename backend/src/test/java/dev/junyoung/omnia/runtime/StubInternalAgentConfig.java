package dev.junyoung.omnia.runtime;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import dev.junyoung.omnia.agent.Permission;
import dev.junyoung.omnia.runtime.internal.agent.AgentExecution;
import dev.junyoung.omnia.runtime.internal.agent.InternalAgent;

/** 내장 구현이 없는 runtime에서 프로필·트리거 관리를 검증하기 위한 테스트용 구현. */
@TestConfiguration
public class StubInternalAgentConfig {

	public static final String KIND = "STUB";

	@Bean
	InternalAgent stubInternalAgent() {
		return new InternalAgent() {
			@Override
			public String kind() {
				return KIND;
			}

			@Override
			public Permission requiredPermission() {
				return Permission.CURATION_PROCESS;
			}

			@Override
			public boolean execute(AgentExecution execution) {
				return true;
			}
		};
	}
}
