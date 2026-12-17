package dev.junyoung.omnia.llm.internal.cache;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class ModelClientCache {

	private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

	private record Entry(UUID providerId, ChatClient client) {
	}

	public ChatClient get(UUID modelId) {
		Entry entry = entries.get(modelId);
		return entry == null ? null : entry.client();
	}

	/** 동시에 만든 쪽이 있으면 먼저 들어간 것을 돌려준다. */
	public ChatClient putIfAbsent(UUID modelId, UUID providerId, ChatClient client) {
		Entry existing = entries.putIfAbsent(modelId, new Entry(providerId, client));
		return existing == null ? client : existing.client();
	}

	public ChatClient getOrCreate(UUID modelId, Supplier<ChatClient> factory) {
		synchronized (entries) {
			ChatClient existing = get(modelId);
			return existing != null ? existing : factory.get();
		}
	}

	public void invalidateAll() {
		afterCommit(() -> {
			synchronized (entries) {
				entries.clear();
			}
		});
	}

	public void invalidateModel(UUID modelId) {
		afterCommit(() -> entries.remove(modelId));
	}

	public void invalidateProvider(UUID providerId) {
		afterCommit(() -> entries.values().removeIf(entry -> entry.providerId().equals(providerId)));
	}

	// 커밋 전에 지우면 다른 요청이 옛 설정으로 다시 채울 수 있어 커밋 뒤에 지운다.
	private static void afterCommit(Runnable action) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			action.run();
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				action.run();
			}
		});
	}
}
