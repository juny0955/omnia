package dev.junyoung.omnia.curation.internal.processing;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class ItemDeadline {

	private final long end;

	ItemDeadline(Duration timeout) {
		end = System.nanoTime() + timeout.toNanos();
	}

	Duration remaining() {
		long nanos = end - System.nanoTime();
		if (nanos <= 0)
			throw new IllegalStateException("항목 처리 제한 시간을 넘었다");
		return Duration.ofNanos(nanos);
	}

	<T> T call(ExecutorService executor, Callable<T> task) throws Exception {
		long nanos = remaining().toNanos();
		var future = executor.submit(task);
		try {
			return future.get(nanos, TimeUnit.NANOSECONDS);
		} catch (TimeoutException e) {
			future.cancel(true);
			throw new IllegalStateException("항목 처리 제한 시간을 넘었다", e);
		} catch (InterruptedException e) {
			future.cancel(true);
			Thread.currentThread().interrupt();
			throw e;
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}
}
