package dev.junyoung.omnia.registry.internal.repository;

import static dev.junyoung.omnia.registry.internal.persistence.jooq.Tables.ASSET;
import static dev.junyoung.omnia.registry.internal.persistence.jooq.Tables.ASSET_ACCESS;
import static dev.junyoung.omnia.registry.internal.persistence.jooq.Tables.ASSET_VERSION;
import static org.jooq.impl.DSL.exists;
import static org.jooq.impl.DSL.max;
import static org.jooq.impl.DSL.select;
import static org.jooq.impl.DSL.selectOne;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

import dev.junyoung.omnia.registry.AssetAccessGrant;
import dev.junyoung.omnia.registry.AssetContent;
import dev.junyoung.omnia.registry.AssetSummary;
import dev.junyoung.omnia.registry.AssetType;
import dev.junyoung.omnia.registry.AssetVersionContent;
import dev.junyoung.omnia.registry.AssetVersionSummary;
import dev.junyoung.omnia.registry.internal.persistence.jooq.tables.AssetVersion;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class AssetRepository {

	private static final AssetVersion NEWER = ASSET_VERSION.as("newer");

	private final DSLContext dsl;

	public UUID insertAsset(AssetType type, String name, String description) {
		return dsl.insertInto(ASSET)
			.set(ASSET.TYPE, type.name())
			.set(ASSET.NAME, name)
			.set(ASSET.DESCRIPTION, description)
			.returning(ASSET.ID)
			.fetchSingle()
			.getId();
	}

	public void insertVersion(UUID assetId, int version, String body) {
		dsl.insertInto(ASSET_VERSION)
			.set(ASSET_VERSION.ASSET_ID, assetId)
			.set(ASSET_VERSION.VERSION, version)
			.set(ASSET_VERSION.BODY, body)
			.execute();
	}

	public boolean existsAsset(UUID assetId) {
		return dsl.fetchExists(ASSET, ASSET.ID.eq(assetId));
	}

	public void touchAsset(UUID assetId) {
		dsl.update(ASSET)
			.set(ASSET.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(ASSET.ID.eq(assetId))
			.execute();
	}

	public Optional<LatestVersion> findLatestVersion(UUID assetId) {
		return dsl.select(ASSET_VERSION.VERSION, ASSET_VERSION.BODY)
			.from(ASSET_VERSION)
			.where(ASSET_VERSION.ASSET_ID.eq(assetId))
			.orderBy(ASSET_VERSION.VERSION.desc())
			.limit(1)
			.fetchOptional(r -> new LatestVersion(r.value1(), r.value2()));
	}

	public List<AssetVersionSummary> listVersions(UUID assetId) {
		return dsl.select(ASSET_VERSION.VERSION, ASSET_VERSION.CREATED_AT)
			.from(ASSET_VERSION)
			.where(ASSET_VERSION.ASSET_ID.eq(assetId))
			.orderBy(ASSET_VERSION.VERSION.desc())
			.fetch(r -> new AssetVersionSummary(r.value1(), r.value2()));
	}

	public Optional<AssetVersionContent> findVersion(UUID assetId, int version) {
		return dsl.select(ASSET_VERSION.VERSION, ASSET_VERSION.BODY, ASSET_VERSION.CREATED_AT)
			.from(ASSET_VERSION)
			.where(ASSET_VERSION.ASSET_ID.eq(assetId))
			.and(ASSET_VERSION.VERSION.eq(version))
			.fetchOptional(r -> new AssetVersionContent(r.value1(), r.value2(), r.value3()));
	}

	/** 이미 있으면 그대로 둔다. */
	public void insertAccess(UUID agentId, UUID assetId) {
		dsl.insertInto(ASSET_ACCESS)
			.set(ASSET_ACCESS.AGENT_ID, agentId)
			.set(ASSET_ACCESS.ASSET_ID, assetId)
			.onConflictDoNothing()
			.execute();
	}

	public List<AssetAccessGrant> listAccess(UUID assetId) {
		return dsl.select(ASSET_ACCESS.AGENT_ID, ASSET_ACCESS.CREATED_AT)
			.from(ASSET_ACCESS)
			.where(ASSET_ACCESS.ASSET_ID.eq(assetId))
			.orderBy(ASSET_ACCESS.CREATED_AT, ASSET_ACCESS.AGENT_ID)
			.fetch(r -> new AssetAccessGrant(r.value1(), r.value2()));
	}

	public void deleteAccess(UUID agentId, UUID assetId) {
		dsl.deleteFrom(ASSET_ACCESS)
			.where(ASSET_ACCESS.AGENT_ID.eq(agentId))
			.and(ASSET_ACCESS.ASSET_ID.eq(assetId))
			.execute();
	}

	public List<AssetSummary> listSummaries(AssetType type) {
		return summaries(ASSET.TYPE.eq(type.name()));
	}

	public List<AssetSummary> listAccessibleSummaries(UUID agentId, AssetType type) {
		return summaries(ASSET.TYPE.eq(type.name()).and(accessibleBy(agentId)));
	}

	public Optional<AssetContent> findAccessibleContent(UUID agentId, AssetType type, String name) {
		return dsl.select(ASSET.TYPE, ASSET.NAME, ASSET_VERSION.VERSION, ASSET_VERSION.BODY)
			.from(ASSET)
			.join(ASSET_VERSION).on(ASSET_VERSION.ASSET_ID.eq(ASSET.ID))
			.where(ASSET.TYPE.eq(type.name()))
			.and(ASSET.NAME.eq(name))
			.and(accessibleBy(agentId))
			.and(isLatest())
			.fetchOptional(r -> new AssetContent(AssetType.valueOf(r.value1()), r.value2(), r.value3(), r.value4()));
	}

	public Optional<AssetContent> findAccessibleContentById(UUID agentId, UUID assetId) {
		return dsl.select(ASSET.TYPE, ASSET.NAME, ASSET_VERSION.VERSION, ASSET_VERSION.BODY)
			.from(ASSET)
			.join(ASSET_VERSION).on(ASSET_VERSION.ASSET_ID.eq(ASSET.ID))
			.where(ASSET.ID.eq(assetId))
			.and(accessibleBy(agentId))
			.and(isLatest())
			.fetchOptional(r -> new AssetContent(AssetType.valueOf(r.value1()), r.value2(), r.value3(), r.value4()));
	}

	private List<AssetSummary> summaries(Condition condition) {
		return dsl.select(ASSET.ID, ASSET.TYPE, ASSET.NAME, ASSET.DESCRIPTION, ASSET_VERSION.VERSION)
			.from(ASSET)
			.join(ASSET_VERSION).on(ASSET_VERSION.ASSET_ID.eq(ASSET.ID))
			.where(condition)
			.and(isLatest())
			.orderBy(ASSET.NAME)
			.fetch(r -> new AssetSummary(r.value1(), AssetType.valueOf(r.value2()), r.value3(), r.value4(), r.value5()));
	}

	private static Condition isLatest() {
		return ASSET_VERSION.VERSION.eq(
			select(max(NEWER.VERSION)).from(NEWER).where(NEWER.ASSET_ID.eq(ASSET.ID)));
	}

	private static Condition accessibleBy(UUID agentId) {
		return exists(selectOne().from(ASSET_ACCESS)
			.where(ASSET_ACCESS.ASSET_ID.eq(ASSET.ID))
			.and(ASSET_ACCESS.AGENT_ID.eq(agentId)));
	}

	public record LatestVersion(int version, String body) {
	}
}
