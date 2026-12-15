package dev.junyoung.omnia.llm.internal.adapter;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

import dev.junyoung.omnia.llm.ApiType;

@Component
public class ChatModelFactory {

	private final Map<ApiType, ChatModelAdapter> adapters = new EnumMap<>(ApiType.class);

	ChatModelFactory(List<ChatModelAdapter> adapters) {
		for (ChatModelAdapter adapter : adapters) {
			if (this.adapters.put(adapter.apiType(), adapter) != null) {
				throw new IllegalStateException("duplicate chat model adapter: " + adapter.apiType());
			}
		}
	}

	public ChatModel create(ApiType apiType, AdapterConfig config) {
		ChatModelAdapter adapter = adapters.get(apiType);
		if (adapter == null) {
			throw new IllegalStateException("no chat model adapter for " + apiType);
		}
		return adapter.create(config);
	}
}
