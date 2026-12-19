package dev.junyoung.omnia.memory;

import java.util.UUID;

/** 제안의 입력 기억과 제안 당시 버전. */
public record SourceRef(UUID memoryId, int version) {
}
