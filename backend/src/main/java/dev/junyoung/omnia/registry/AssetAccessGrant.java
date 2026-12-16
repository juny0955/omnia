package dev.junyoung.omnia.registry;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AssetAccessGrant(UUID machineId, OffsetDateTime grantedAt) {
}
