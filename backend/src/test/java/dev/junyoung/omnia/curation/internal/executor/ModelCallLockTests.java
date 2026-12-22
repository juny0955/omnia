package dev.junyoung.omnia.curation.internal.executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("큐레이션 모델 경합")
class ModelCallLockTests {
	@Test
	@DisplayName("같은 모델은 기다리다 시간 초과하고 다른 모델은 호출할 수 있다")
	void serializesSameModelOnly() throws Exception {
		var lock = new ModelCallLock();
		var id = UUID.randomUUID();
		var entered = new CountDownLatch(1);
		var release = new CountDownLatch(1);
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			var first = executor.submit(() -> lock.call(id, Duration.ofSeconds(2), () -> {
				entered.countDown();
				assertThat(release.await(2, TimeUnit.SECONDS)).isTrue();
				return 1;
			}));
			assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
			assertThat(lock.call(UUID.randomUUID(), Duration.ofSeconds(1), () -> 2)).isEqualTo(2);
			assertThatThrownBy(() -> lock.call(id, Duration.ofMillis(50), () -> 3))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("대기");
			release.countDown();
			assertThat(first.get(2, TimeUnit.SECONDS)).isEqualTo(1);
			assertThat(lock.call(id, Duration.ofSeconds(1), () -> 4)).isEqualTo(4);
		}
	}

	@Test
	@DisplayName("모델 호출이 실패해도 잠금을 해제한다")
	void releasesAfterFailure() throws Exception {
		var lock = new ModelCallLock();
		var id = UUID.randomUUID();
		assertThatThrownBy(() -> lock.call(id, Duration.ofSeconds(1), () -> { throw new IllegalStateException("실패"); }))
			.hasMessage("실패");
		assertThat(lock.call(id, Duration.ofSeconds(1), () -> 1)).isEqualTo(1);
	}
}
