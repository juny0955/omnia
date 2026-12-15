package dev.junyoung.omnia.registry;

import java.time.OffsetDateTime;

public record AssetVersionSummary(int version, OffsetDateTime createdAt) {
}
