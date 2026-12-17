package dev.junyoung.omnia.curation.internal.processing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import dev.junyoung.omnia.curation.internal.executor.CurationExecutor.RoutingDecision;
import dev.junyoung.omnia.decision.BooleanDecision;
import dev.junyoung.omnia.decision.Decisions;
import dev.junyoung.omnia.decision.Policy;
import dev.junyoung.omnia.ingestion.processing.ClaimedInbox;
import dev.junyoung.omnia.project.core.ProjectReader;

@DisplayName("큐레이션 도메인 라우터")
class CurationRouterTests {
	private final Decisions decisions = mock(Decisions.class);
	private final ProjectReader projects = mock(ProjectReader.class);
	private final ClaimedInbox item = new ClaimedInbox(UUID.randomUUID(), "제목", "내용", Map.of(), 1);


	@Test
	@DisplayName("반려 사유가 비면 기본 사유를 쓴다")
	void blankRejectionReason() {
		var router = new CurationRouter(decisions, projects);
		assertThat(java.util.Arrays.asList(null, "", " ").stream().map(reason -> router.routeWithLlm(item, List.of(), new RoutingDecision(true, reason, false, null)).rejectionReason())).containsExactly("보존 가치 낮음", "보존 가치 낮음", "보존 가치 낮음");
	}

	@Test
	@DisplayName("가치 판단 경계 이하는 반려한다")
	void valueBoundary() {
		when(decisions.decide(any(Policy.class), anyString(), isNull(), any())).thenReturn(new BooleanDecision(0.3));
		var result = new CurationRouter(decisions, projects).route(item, null, new dev.junyoung.omnia.curation.internal.service.TuningSnapshot(true, 0.3, 0.7, 0.7, 3, 20));
		assertThat(result.targets()).isEmpty();
		assertThat(result.rejectionReason()).contains("가치");
	}

	@Test
	@DisplayName("도메인 경계는 선택하지 않는다")
	void domainBoundary() {
		when(decisions.decide(any(Policy.class), anyString(), isNull(), any()))
			.thenReturn(new BooleanDecision(0.9), new BooleanDecision(0.7), new BooleanDecision(0.7));
		var result = new CurationRouter(decisions, projects).route(item, null, new dev.junyoung.omnia.curation.internal.service.TuningSnapshot(true, 0.3, 0.7, 0.7, 3, 20));
		assertThat(result.targets()).isEmpty();
		assertThat(result.rejectionReason()).contains("도메인");
	}
	@Test
	@DisplayName("실행 설정의 반려 기준을 사용한다")
	void usesRunThreshold() {
		when(decisions.decide(any(Policy.class), anyString(), isNull(), any())).thenReturn(new BooleanDecision(0.5));
		var tuning = new dev.junyoung.omnia.curation.internal.service.TuningSnapshot(true, 0.6, 0.7, 0.7, 3, 20);
		assertThat(new CurationRouter(decisions, projects).route(item, null, tuning).targets()).isEmpty();
	}

}
