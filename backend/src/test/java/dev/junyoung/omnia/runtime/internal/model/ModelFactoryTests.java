package dev.junyoung.omnia.runtime.internal.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("실행 모델 정적 팩토리")
class ModelFactoryTests {

	@Test
	@DisplayName("RunStart.of는 프로필 설정으로 시작 값을 만들고 모델 식별자와 프롬프트 버전은 비운다")
	void runStartFromProfile() {
		ProfileConfig profile = new ProfileConfig(UUID.randomUUID(), UUID.randomUUID(), "기본", "CURATOR",
			UUID.randomUUID(), UUID.randomUUID(), 20, 120, true);
		UUID triggerId = UUID.randomUUID();

		RunStart start = RunStart.of(profile, triggerId, TriggerType.SCHEDULE);

		assertThat(start.agentId()).isEqualTo(profile.agentId());
		assertThat(start.profileId()).isEqualTo(profile.id());
		assertThat(start.triggerId()).isEqualTo(triggerId);
		assertThat(start.kind()).isEqualTo("CURATOR");
		assertThat(start.triggerType()).isEqualTo(TriggerType.SCHEDULE);
		assertThat(start.llmModelId()).isEqualTo(profile.llmModelId());
		assertThat(start.promptAssetId()).isEqualTo(profile.promptAssetId());
		assertThat(start.model()).isNull();
		assertThat(start.promptVersion()).isNull();
	}

	@Test
	@DisplayName("ItemRecord.succeeded와 failed는 결과를 채우고 종료 시각을 지금으로 둔다")
	void itemRecordFactories() {
		UUID subject = UUID.randomUUID();
		Instant startedAt = Instant.now().minusSeconds(3);

		ItemRecord ok = ItemRecord.succeeded("INBOX_ITEM", subject, "COMPLETED", startedAt, 10, 5);
		ItemRecord failed = ItemRecord.failed("INBOX_ITEM", subject, "PENDING", "실패 사유", startedAt, null, null);

		assertThat(ok.outcome()).isEqualTo(ItemOutcome.SUCCEEDED);
		assertThat(ok.result()).isEqualTo("COMPLETED");
		assertThat(ok.errorMessage()).isNull();
		assertThat(ok.inputTokens()).isEqualTo(10);
		assertThat(ok.finishedAt()).isAfterOrEqualTo(startedAt);
		assertThat(failed.outcome()).isEqualTo(ItemOutcome.FAILED);
		assertThat(failed.result()).isEqualTo("PENDING");
		assertThat(failed.errorMessage()).isEqualTo("실패 사유");
		assertThat(failed.inputTokens()).isNull();
	}
}
