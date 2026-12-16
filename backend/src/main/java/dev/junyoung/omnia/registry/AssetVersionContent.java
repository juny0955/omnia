package dev.junyoung.omnia.registry;

import java.time.OffsetDateTime;
import java.util.List;

public record AssetVersionContent(int version, List<AssetFile> files, OffsetDateTime createdAt) {
}
