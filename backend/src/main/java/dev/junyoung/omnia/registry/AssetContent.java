package dev.junyoung.omnia.registry;

import java.util.List;

public record AssetContent(AssetType type, String name, AssetTarget target, int version, List<AssetFile> files) {
}
