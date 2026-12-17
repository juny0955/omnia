package dev.junyoung.omnia.curation.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import dev.junyoung.omnia.curation.internal.CurationProperties;
import dev.junyoung.omnia.curation.internal.DecisionProperties;
import dev.junyoung.omnia.curation.internal.repository.SettingRepository;

@DisplayName("큐레이션 튜닝 출처")
class CurationTuningServiceTests {
	@Test
	@DisplayName("DB가 설정값보다 우선하고 재정의 해제 시 설정값이 적용된다")
	void configuredFallback() {
		var repository = mock(SettingRepository.class);
		when(repository.getTuning()).thenReturn(new TuningSnapshot(null, 0.4, null, null, null, null),
			new TuningSnapshot(null, null, null, null, null, null));
		var service = new CurationTuningService(repository, new DecisionProperties(false, 0.2, null, null),
			new CurationProperties(7, null, null));
		var initial = service.get();
		assertThat(initial.rejectBelow().source()).isEqualTo("DATABASE");
		assertThat(initial.rejectBelow().fallbackValue()).isEqualTo(0.2);
		assertThat(initial.rejectBelow().fallbackSource()).isEqualTo("CONFIGURATION");
		assertThat(initial.decisionEnabled().source()).isEqualTo("CONFIGURATION");
		assertThat(initial.maxConsecutiveFailures().source()).isEqualTo("CONFIGURATION");
		assertThat(initial.maxChanges().source()).isEqualTo("DEFAULT");
		var cleared = service.get();
		assertThat(cleared.rejectBelow().value()).isEqualTo(0.2);
		assertThat(cleared.rejectBelow().source()).isEqualTo("CONFIGURATION");
	}
}
