package dev.junyoung.omnia.runtime.internal.curator;

import java.time.Duration;
import java.util.UUID;

import org.springframework.ai.chat.client.ChatClient;

/** 항목 처리에 필요한, 실행 시작 시점에 고정된 값. */
public record CuratorContext(UUID agentId, ChatClient chatClient, String systemPrompt, Duration itemTimeout) {
}
