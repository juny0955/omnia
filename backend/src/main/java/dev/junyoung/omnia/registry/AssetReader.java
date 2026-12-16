package dev.junyoung.omnia.registry;

import java.util.List;
import java.util.UUID;

/** 머신가 접근 권한을 받은 자산만 읽는다. */
public interface AssetReader {

	/** 접근 권한이 있는 자산의 최신 버전 요약을 이름 순으로 돌려준다. */
	List<AssetSummary> list(UUID machineId, AssetType type);

	/**
	 * 최신 버전을 돌려준다.
	 *
	 * @throws AssetNotFoundException 자산이 없거나 접근 권한이 없을 때(존재 여부를 드러내지 않는다)
	 */
	AssetContent get(UUID machineId, AssetType type, String name, AssetTarget target);

	/**
	 * 자산 id로 최신 버전을 돌려준다.
	 *
	 * @throws AssetNotFoundException 자산이 없거나 접근 권한이 없을 때(존재 여부를 드러내지 않는다)
	 */
	AssetContent getById(UUID machineId, UUID assetId);
}
