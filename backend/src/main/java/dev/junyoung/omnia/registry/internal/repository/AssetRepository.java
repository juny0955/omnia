package dev.junyoung.omnia.registry.internal.repository;

import static dev.junyoung.omnia.registry.internal.persistence.jooq.Tables.ASSET;
import static dev.junyoung.omnia.registry.internal.persistence.jooq.Tables.ASSET_ACCESS;
import static dev.junyoung.omnia.registry.internal.persistence.jooq.Tables.ASSET_FILE;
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
import dev.junyoung.omnia.registry.AssetFile;
import dev.junyoung.omnia.registry.AssetTarget;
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

	public UUID insertAsset(AssetType type, String name, AssetTarget target, String description) {
		return dsl.insertInto(ASSET)
			.set(ASSET.TYPE, type.name())
			.set(ASSET.NAME, name)
			.set(ASSET.TARGET, target.name())
			.set(ASSET.DESCRIPTION, description)
			.returning(ASSET.ID)
			.fetchSingle()
			.getId();
	}

	public void insertVersion(UUID assetId, int version, List<AssetFile> files) {
		dsl.insertInto(ASSET_VERSION)
			.set(ASSET_VERSION.ASSET_ID, assetId)
			.set(ASSET_VERSION.VERSION, version)
			.execute();
		for (AssetFile file : files) {
			dsl.insertInto(ASSET_FILE)
				.set(ASSET_FILE.ASSET_ID, assetId)
				.set(ASSET_FILE.VERSION, version)
				.set(ASSET_FILE.PATH, file.path())
				.set(ASSET_FILE.CONTENT, file.content())
				.execute();
		}
	}

	private List<AssetFile> files(UUID assetId, int version) {
		return dsl.select(ASSET_FILE.PATH, ASSET_FILE.CONTENT).from(ASSET_FILE)
			.where(ASSET_FILE.ASSET_ID.eq(assetId)).and(ASSET_FILE.VERSION.eq(version))
			.fetch(r -> new AssetFile(r.value1(), r.value2())).stream()
			.sorted(java.util.Comparator.comparing(AssetFile::path)).toList();
	}

	public int deleteAsset(UUID assetId) {
		return dsl.deleteFrom(ASSET).where(ASSET.ID.eq(assetId)).execute();
	}

	public boolean existsAsset(UUID assetId) {
		return dsl.fetchExists(ASSET, ASSET.ID.eq(assetId));
	}

	public record AssetKind(AssetType type, AssetTarget target) {}

	public Optional<AssetKind> findKind(UUID assetId) {
		return dsl.select(ASSET.TYPE, ASSET.TARGET).from(ASSET).where(ASSET.ID.eq(assetId))
			.fetchOptional(r -> new AssetKind(AssetType.valueOf(r.value1()), AssetTarget.valueOf(r.value2())));
	}

	public void touchAsset(UUID assetId) {
		dsl.update(ASSET)
			.set(ASSET.UPDATED_AT, DSL.currentOffsetDateTime())
			.where(ASSET.ID.eq(assetId))
			.execute();
	}

	public Optional<LatestVersion> findLatestVersion(UUID assetId) {
		return dsl.select(ASSET_VERSION.VERSION).from(ASSET_VERSION)
			.where(ASSET_VERSION.ASSET_ID.eq(assetId)).orderBy(ASSET_VERSION.VERSION.desc())
			.limit(1).fetchOptional(r -> new LatestVersion(r.value1(), files(assetId, r.value1())));
	}

	public List<AssetVersionSummary> listVersions(UUID assetId) {
		return dsl.select(ASSET_VERSION.VERSION, ASSET_VERSION.CREATED_AT)
			.from(ASSET_VERSION)
			.where(ASSET_VERSION.ASSET_ID.eq(assetId))
			.orderBy(ASSET_VERSION.VERSION.desc())
			.fetch(r -> new AssetVersionSummary(r.value1(), r.value2()));
	}

	public Optional<AssetVersionContent> findVersion(UUID assetId, int version) {
		return dsl.select(ASSET_VERSION.VERSION, ASSET_VERSION.CREATED_AT).from(ASSET_VERSION)
			.where(ASSET_VERSION.ASSET_ID.eq(assetId)).and(ASSET_VERSION.VERSION.eq(version))
			.fetchOptional(r -> new AssetVersionContent(r.value1(), files(assetId, r.value1()), r.value2()));
	}

	/** 이미 있으면 그대로 둔다. */
	public void insertAccess(UUID machineId, UUID assetId) {
		dsl.insertInto(ASSET_ACCESS)
			.set(ASSET_ACCESS.MACHINE_ID, machineId)
			.set(ASSET_ACCESS.ASSET_ID, assetId)
			.onConflictDoNothing()
			.execute();
	}

	public List<AssetAccessGrant> listAccess(UUID assetId) {
		return dsl.select(ASSET_ACCESS.MACHINE_ID, ASSET_ACCESS.CREATED_AT)
			.from(ASSET_ACCESS)
			.where(ASSET_ACCESS.ASSET_ID.eq(assetId))
			.orderBy(ASSET_ACCESS.CREATED_AT, ASSET_ACCESS.MACHINE_ID)
			.fetch(r -> new AssetAccessGrant(r.value1(), r.value2()));
	}

	public void deleteAccess(UUID machineId, UUID assetId) {
		dsl.deleteFrom(ASSET_ACCESS)
			.where(ASSET_ACCESS.MACHINE_ID.eq(machineId))
			.and(ASSET_ACCESS.ASSET_ID.eq(assetId))
			.execute();
	}

	public List<AssetSummary> listSummaries(AssetType type) {
		return summaries(ASSET.TYPE.eq(type.name()));
	}

	public List<AssetSummary> listAccessibleSummaries(UUID machineId, AssetType type) {
		return summaries(ASSET.TYPE.eq(type.name()).and(accessibleBy(machineId)));
	}

	public Optional<AssetContent> findAccessibleContent(UUID machineId, AssetType type, String name, AssetTarget target) {
		return content(ASSET.TYPE.eq(type.name()).and(ASSET.NAME.eq(name)).and(ASSET.TARGET.eq(target.name()))
			.and(accessibleBy(machineId)));
	}

	public Optional<AssetContent> findAccessibleContentById(UUID machineId, UUID assetId) {
		return content(ASSET.ID.eq(assetId).and(accessibleBy(machineId)));
	}

	private Optional<AssetContent> content(Condition condition) {
		return dsl.select(ASSET.ID, ASSET.TYPE, ASSET.NAME, ASSET.TARGET, ASSET_VERSION.VERSION)
			.from(ASSET).join(ASSET_VERSION).on(ASSET_VERSION.ASSET_ID.eq(ASSET.ID))
			.where(condition).and(isLatest())
			.fetchOptional(r -> new AssetContent(AssetType.valueOf(r.value2()), r.value3(),
				AssetTarget.valueOf(r.value4()), r.value5(), files(r.value1(), r.value5())));
	}

	private List<AssetSummary> summaries(Condition condition) {
		return dsl.select(ASSET.ID, ASSET.TYPE, ASSET.NAME, ASSET.TARGET, ASSET.DESCRIPTION, ASSET_VERSION.VERSION, ASSET.IS_DEFAULT)
			.from(ASSET).join(ASSET_VERSION).on(ASSET_VERSION.ASSET_ID.eq(ASSET.ID))
			.where(condition).and(isLatest()).orderBy(ASSET.NAME, ASSET.TARGET)
			.fetch(r -> new AssetSummary(r.value1(), AssetType.valueOf(r.value2()), r.value3(),
				AssetTarget.valueOf(r.value4()), r.value5(), r.value6(), r.value7()));
	}

	public int setDefault(UUID assetId, boolean isDefault) {
		return dsl.update(ASSET).set(ASSET.IS_DEFAULT, isDefault).where(ASSET.ID.eq(assetId)).execute();
	}

	public void grantDefaultAccess(UUID machineId) {
		dsl.insertInto(ASSET_ACCESS, ASSET_ACCESS.MACHINE_ID, ASSET_ACCESS.ASSET_ID)
			.select(select(DSL.val(machineId), ASSET.ID).from(ASSET).where(ASSET.IS_DEFAULT.isTrue()))
			.onConflictDoNothing().execute();
	}

	private static Condition isLatest() {
		return ASSET_VERSION.VERSION.eq(
			select(max(NEWER.VERSION)).from(NEWER).where(NEWER.ASSET_ID.eq(ASSET.ID)));
	}

	private static Condition accessibleBy(UUID machineId) {
		return exists(selectOne().from(ASSET_ACCESS)
			.where(ASSET_ACCESS.ASSET_ID.eq(ASSET.ID))
			.and(ASSET_ACCESS.MACHINE_ID.eq(machineId)));
	}

	public record LatestVersion(int version, List<AssetFile> files) {
	}
}
