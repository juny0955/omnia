package dev.junyoung.omnia.registry;

import java.util.UUID;

/** 목록용 요약. version은 최신 버전이다. */
public record AssetSummary(UUID id, AssetType type, String name, String description, int version) {
}
