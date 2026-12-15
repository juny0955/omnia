package dev.junyoung.omnia.registry;

import java.time.OffsetDateTime;

public record AssetVersionContent(int version, String body, OffsetDateTime createdAt) {
}
