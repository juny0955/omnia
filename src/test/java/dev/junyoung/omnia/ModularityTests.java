package dev.junyoung.omnia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

@DisplayName("모듈 구조")
class ModularityTests {

	@Test
	@DisplayName("모듈 경계 규칙을 지킨다")
	void verifiesModularStructure() {
		ApplicationModules.of(OmniaApplication.class).verify();
	}

}
