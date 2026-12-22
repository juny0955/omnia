package dev.junyoung.omnia.curation.internal.executor;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Component;

@Component
public class ModelCallLock {
	// shortcut: 단일 인스턴스 전제, 여러 인스턴스로 늘리면 DB advisory lock으로 바꾼다
	private final ConcurrentHashMap<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();

	public <T> T call(UUID modelId, Duration timeout, Callable<T> action) throws Exception {
		ReentrantLock lock = locks.computeIfAbsent(modelId, ignored -> new ReentrantLock());
		if (!lock.tryLock(timeout.toNanos(), TimeUnit.NANOSECONDS))
			throw new IllegalStateException("모델 사용 대기 제한 시간을 넘었다");
		try {
			return action.call();
		} finally {
			lock.unlock();
		}
	}
}
