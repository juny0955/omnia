package dev.junyoung.omnia.registry;

import java.util.UUID;

public record AssetSummary(UUID id, AssetType type, String name, AssetTarget target, String description, int version, boolean isDefault) {
}
