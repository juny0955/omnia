package dev.junyoung.omnia.curation.internal.maintenance;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.stereotype.Component;

import dev.junyoung.omnia.llm.models.LlmModels;
import dev.junyoung.omnia.memory.maintenance.MaintenanceDecision;
import dev.junyoung.omnia.memory.maintenance.MaintenanceLlm;
import lombok.RequiredArgsConstructor;

/** 큐레이션과 같은 모델 설정으로 유지보수 판단을 한 번 호출한다. 제한 시간을 넘기면 호출을 취소한다. */
@Component
@RequiredArgsConstructor
class ChatMaintenanceLlm {

	private final LlmModels models;
	private final ExecutorService curationItemExecutor;

	MaintenanceLlm open(UUID llmModelId, Duration timeout) {
		var client = models.chatClient(llmModelId);
		return (system, user) -> {
			// 본문의 중괄호가 템플릿 변수로 해석되지 않도록 매개변수로 넘긴다.
			Future<MaintenanceDecision> call = curationItemExecutor.submit(() -> client.prompt()
				.system(s -> s.text("{system}").param("system", system))
				.user(u -> u.text("{user}").param("user", user))
				.call().entity(MaintenanceDecision.class));
			try {
				return call.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
			} catch (TimeoutException e) {
				call.cancel(true);
				throw new IllegalStateException("기억 유지보수 판단 제한 시간을 넘었다", e);
			} catch (InterruptedException e) {
				call.cancel(true);
				throw e;
			} catch (ExecutionException e) {
				throw e.getCause() instanceof Exception cause ? cause : e;
			}
		};
	}
}
