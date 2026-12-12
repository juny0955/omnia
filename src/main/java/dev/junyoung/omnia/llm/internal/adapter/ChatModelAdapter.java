package dev.junyoung.omnia.llm.internal.adapter;

import org.springframework.ai.chat.model.ChatModel;

import dev.junyoung.omnia.llm.ApiType;

/** API 방식 하나에 대응해 ChatModel을 만든다. */
public interface ChatModelAdapter {

	ApiType apiType();

	ChatModel create(AdapterConfig config);
}
