package dev.junyoung.omnia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("마이그레이션")
class MigrationTests {

	// 앱 기동 시 Flyway가 마이그레이션을 적용하므로, 컨텍스트가 뜨면 통과한다.
	@Test
	@DisplayName("마이그레이션이 적용된다")
	void migrationsApply() {
	}
}
