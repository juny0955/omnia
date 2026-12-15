package dev.junyoung.omnia.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("에이전트의 자산 조회")
class AssetReaderTests {

	@Autowired
	AssetReader reader;

	@Autowired
	AssetAdministration administration;

	private UUID register(String name, String body) {
		return administration.register(new RegisterAssetCommand(AssetType.PROMPT, name, "설명", body));
	}

	@Test
	@DisplayName("접근 권한이 있으면 최신 버전을 읽는다")
	void readsLatestVersion() {
		UUID agentId = UUID.randomUUID();
		UUID assetId = register("read-latest", "v1");
		administration.publish(new PublishAssetCommand(assetId, "v2"));
		administration.grantAccess(agentId, assetId);

		AssetContent content = reader.get(agentId, AssetType.PROMPT, "read-latest");

		assertThat(content).isEqualTo(new AssetContent(AssetType.PROMPT, "read-latest", 2, "v2"));
	}

	@Test
	@DisplayName("접근 권한이 없으면 없는 자산과 같은 예외가 난다")
	void deniesWithoutAccess() {
		register("read-denied", "본문");

		assertThatThrownBy(() -> reader.get(UUID.randomUUID(), AssetType.PROMPT, "read-denied"))
			.isInstanceOf(AssetNotFoundException.class)
			.hasMessageContaining("read-denied");
	}

	@Test
	@DisplayName("다른 에이전트가 접근 권한을 가져도 읽을 수 없다")
	void otherAgentAccessDoesNotLeak() {
		UUID owner = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		UUID assetId = register("read-leak", "본문");
		administration.grantAccess(owner, assetId);

		assertThatThrownBy(() -> reader.get(other, AssetType.PROMPT, "read-leak"))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("없는 이름은 거부한다")
	void rejectsUnknownName() {
		assertThatThrownBy(() -> reader.get(UUID.randomUUID(), AssetType.PROMPT, "read-missing"))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("접근을 회수하면 더 이상 읽을 수 없다")
	void revokedAccessIsDenied() {
		UUID agentId = UUID.randomUUID();
		UUID assetId = register("read-revoked", "본문");
		administration.grantAccess(agentId, assetId);
		reader.get(agentId, AssetType.PROMPT, "read-revoked");

		administration.revokeAccess(agentId, assetId);

		assertThatThrownBy(() -> reader.get(agentId, AssetType.PROMPT, "read-revoked"))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("목록에는 접근 권한이 있는 자산만 최신 버전으로 이름 순으로 나온다")
	void listsOnlyAccessibleAssets() {
		UUID agentId = UUID.randomUUID();
		UUID beta = register("list-b", "b1");
		UUID alpha = register("list-a", "a1");
		register("list-hidden", "숨김");
		administration.publish(new PublishAssetCommand(alpha, "a2"));
		administration.grantAccess(agentId, beta);
		administration.grantAccess(agentId, alpha);

		var summaries = reader.list(agentId, AssetType.PROMPT);

		assertThat(summaries).containsExactly(
			new AssetSummary(alpha, AssetType.PROMPT, "list-a", "설명", 2),
			new AssetSummary(beta, AssetType.PROMPT, "list-b", "설명", 1));
	}

	@Test
	@DisplayName("접근 권한이 하나도 없으면 목록이 비어 있다")
	void listIsEmptyWithoutAccess() {
		register("list-none", "본문");

		assertThat(reader.list(UUID.randomUUID(), AssetType.PROMPT)).isEmpty();
	}

	@Test
	@DisplayName("여러 에이전트가 같은 자산을 읽을 수 있다")
	void sharedAssetIsReadableByEachAgent() {
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		UUID assetId = register("read-shared", "본문");
		administration.grantAccess(first, assetId);
		administration.grantAccess(second, assetId);

		assertThat(reader.get(first, AssetType.PROMPT, "read-shared").body()).isEqualTo("본문");
		assertThat(reader.get(second, AssetType.PROMPT, "read-shared").body()).isEqualTo("본문");
	}

	@Test
	@DisplayName("자산 id로 접근 권한이 있는 최신 버전을 읽는다")
	void readsByIdWithAccess() {
		UUID agentId = UUID.randomUUID();
		UUID assetId = register("read-by-id", "v1");
		administration.publish(new PublishAssetCommand(assetId, "v2"));
		administration.grantAccess(agentId, assetId);

		AssetContent content = reader.getById(agentId, assetId);

		assertThat(content).isEqualTo(new AssetContent(AssetType.PROMPT, "read-by-id", 2, "v2"));
	}

	@Test
	@DisplayName("자산 id 조회도 접근 권한이 없거나 없는 id면 같은 예외가 난다")
	void getByIdDeniesWithoutAccess() {
		UUID assetId = register("read-by-id-denied", "본문");
		administration.grantAccess(UUID.randomUUID(), assetId);

		assertThatThrownBy(() -> reader.getById(UUID.randomUUID(), assetId)).isInstanceOf(AssetNotFoundException.class);
		assertThatThrownBy(() -> reader.getById(UUID.randomUUID(), UUID.randomUUID()))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("자산 id 조회에 null을 주면 거부한다")
	void getByIdRejectsNull() {
		assertThatThrownBy(() -> reader.getById(null, UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> reader.getById(UUID.randomUUID(), null)).isInstanceOf(IllegalArgumentException.class);
	}
}
