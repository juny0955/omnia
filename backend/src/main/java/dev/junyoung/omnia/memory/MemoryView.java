package dev.junyoung.omnia.memory;

import java.util.UUID;

public record MemoryView(UUID id, String title, String content, String scope, String scopeKey, String status,
		int version) {
}
