package dev.junyoung.omnia.registry;

import java.util.List;
import java.util.UUID;

public interface AssetAdministration {

	/**
	 * 자산을 등록하고 본문을 1번 버전으로 저장한다.
	 *
	 * @throws DuplicateAssetException 같은 타입에 같은 이름이 이미 있을 때
	 */
	UUID register(RegisterAssetCommand command);

	void delete(UUID assetId);

	/** 타입별 자산의 최신 버전 요약을 이름 순으로 돌려준다. */
	List<AssetSummary> list(AssetType type);

	/**
	 * 기본 자산 여부를 설정한다. 기존 머신의 접근은 바꾸지 않는다.
	 *
	 * @throws AssetNotFoundException 자산이 없을 때
	 */
	void setDefault(UUID assetId, boolean isDefault);

	/** 머신에 모든 기본 자산의 접근을 허용한다. 이미 허용돼 있으면 그대로 둔다. */
	void grantDefaultAccess(UUID machineId);

	/**
	 * 자산의 버전을 최신순으로 돌려준다.
	 *
	 * @throws AssetNotFoundException 자산이 없을 때
	 */
	List<AssetVersionSummary> listVersions(UUID assetId);

	/**
	 * 지정한 버전의 본문을 돌려준다.
	 *
	 * @throws AssetNotFoundException 자산이나 버전이 없을 때
	 */
	AssetVersionContent getVersion(UUID assetId, int version);

	/**
	 * 새 버전을 추가한다. 최신 버전과 본문이 같으면 버전을 만들지 않는다.
	 *
	 * @throws AssetNotFoundException 자산이 없을 때
	 */
	AssetPublishResult publish(PublishAssetCommand command);

	/**
	 * 자산에 접근이 허용된 머신를 허용한 시각 순으로 돌려준다.
	 *
	 * @throws AssetNotFoundException 자산이 없을 때
	 */
	List<AssetAccessGrant> listAccess(UUID assetId);

	/**
	 * 머신에 자산 접근을 허용한다. 이미 허용돼 있으면 그대로 둔다.
	 *
	 * @throws AssetNotFoundException 자산이 없을 때
	 */
	void grantAccess(UUID machineId, UUID assetId);

	/**
	 * 접근을 회수한다. 허용돼 있지 않으면 그대로 둔다.
	 *
	 * @throws AssetNotFoundException 자산이 없을 때
	 */
	void revokeAccess(UUID machineId, UUID assetId);
}
