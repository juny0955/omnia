package dev.junyoung.omnia.registry;

/** created가 false이면 최신 버전과 본문이 같아 새 버전을 만들지 않은 것이고, version은 현재 최신 버전이다. */
public record AssetPublishResult(int version, boolean created) {
}
