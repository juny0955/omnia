package dev.junyoung.omnia.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.List;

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

	private static List<AssetFile> files(String body) {
		return List.of(new AssetFile("SKILL.md", body));
	}

	private UUID register(String name, String body) {
		return administration.register(new RegisterAssetCommand(AssetType.SKILL, name, AssetTarget.COMMON, "설명", files(body)));
	}

	@Test
	@DisplayName("접근 권한이 있으면 최신 버전을 읽는다")
	void readsLatestVersion() {
		UUID agentId = UUID.randomUUID();
		UUID assetId = register("read-latest", "v1");
		administration.publish(new PublishAssetCommand(assetId, files("v2")));
		administration.grantAccess(agentId, assetId);

		AssetContent content = reader.get(agentId, AssetType.SKILL, "read-latest", AssetTarget.COMMON);

		assertThat(content).isEqualTo(new AssetContent(AssetType.SKILL, "read-latest", AssetTarget.COMMON, 2, files("v2")));
	}

	@Test
	@DisplayName("접근 권한이 없으면 없는 자산과 같은 예외가 난다")
	void deniesWithoutAccess() {
		register("read-denied", "본문");

		assertThatThrownBy(() -> reader.get(UUID.randomUUID(), AssetType.SKILL, "read-denied", AssetTarget.COMMON))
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

		assertThatThrownBy(() -> reader.get(other, AssetType.SKILL, "read-leak", AssetTarget.COMMON))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("없는 이름은 거부한다")
	void rejectsUnknownName() {
		assertThatThrownBy(() -> reader.get(UUID.randomUUID(), AssetType.SKILL, "read-missing", AssetTarget.COMMON))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("접근을 회수하면 더 이상 읽을 수 없다")
	void revokedAccessIsDenied() {
		UUID agentId = UUID.randomUUID();
		UUID assetId = register("read-revoked", "본문");
		administration.grantAccess(agentId, assetId);
		reader.get(agentId, AssetType.SKILL, "read-revoked", AssetTarget.COMMON);

		administration.revokeAccess(agentId, assetId);

		assertThatThrownBy(() -> reader.get(agentId, AssetType.SKILL, "read-revoked", AssetTarget.COMMON))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("목록에는 접근 권한이 있는 자산만 최신 버전으로 이름 순으로 나온다")
	void listsOnlyAccessibleAssets() {
		UUID agentId = UUID.randomUUID();
		UUID beta = register("list-b", "b1");
		UUID alpha = register("list-a", "a1");
		register("list-hidden", "숨김");
		administration.publish(new PublishAssetCommand(alpha, files("a2")));
		administration.grantAccess(agentId, beta);
		administration.grantAccess(agentId, alpha);

		var summaries = reader.list(agentId, AssetType.SKILL);

		assertThat(summaries).containsExactly(
			new AssetSummary(alpha, AssetType.SKILL, "list-a", AssetTarget.COMMON, "설명", 2, false),
			new AssetSummary(beta, AssetType.SKILL, "list-b", AssetTarget.COMMON, "설명", 1, false));
	}

	@Test
	@DisplayName("접근 권한이 하나도 없으면 목록이 비어 있다")
	void listIsEmptyWithoutAccess() {
		register("list-none", "본문");

		assertThat(reader.list(UUID.randomUUID(), AssetType.SKILL)).isEmpty();
	}

	@Test
	@DisplayName("여러 에이전트가 같은 자산을 읽을 수 있다")
	void sharedAssetIsReadableByEachAgent() {
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		UUID assetId = register("read-shared", "본문");
		administration.grantAccess(first, assetId);
		administration.grantAccess(second, assetId);

		assertThat(reader.get(first, AssetType.SKILL, "read-shared", AssetTarget.COMMON).files()).isEqualTo(files("본문"));
		assertThat(reader.get(second, AssetType.SKILL, "read-shared", AssetTarget.COMMON).files()).isEqualTo(files("본문"));
	}

	@Test
	@DisplayName("자산 id로 접근 권한이 있는 최신 버전을 읽는다")
	void readsByIdWithAccess() {
		UUID agentId = UUID.randomUUID();
		UUID assetId = register("read-by-id", "v1");
		administration.publish(new PublishAssetCommand(assetId, files("v2")));
		administration.grantAccess(agentId, assetId);

		AssetContent content = reader.getById(agentId, assetId);

		assertThat(content).isEqualTo(new AssetContent(AssetType.SKILL, "read-by-id", AssetTarget.COMMON, 2, files("v2")));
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
	@Test
	@DisplayName("같은 이름의 도구별 자산을 권한에 따라 구분해 읽는다")
	void distinguishesTargets() {
		UUID agent = UUID.randomUUID();
		UUID common = administration.register(new RegisterAssetCommand(AssetType.SKILL, "shared", AssetTarget.COMMON,
			null, List.of(new AssetFile("SKILL.md", "공통"), new AssetFile("scripts/run", "실행"))));
		UUID codex = administration.register(new RegisterAssetCommand(AssetType.SKILL, "shared", AssetTarget.CODEX,
			null, List.of(new AssetFile("SKILL.md", "코덱스"))));
		assertThat(administration.publish(new PublishAssetCommand(common,
			List.of(new AssetFile("scripts/run", "실행"), new AssetFile("SKILL.md", "공통")))))
			.isEqualTo(new AssetPublishResult(1, false));
		administration.grantAccess(agent, common);
		assertThat(reader.get(agent, AssetType.SKILL, "shared", AssetTarget.COMMON).files())
			.containsExactly(new AssetFile("SKILL.md", "공통"), new AssetFile("scripts/run", "실행"));
		assertThatThrownBy(() -> reader.get(agent, AssetType.SKILL, "shared", AssetTarget.CODEX))
			.isInstanceOf(AssetNotFoundException.class);
		administration.grantAccess(agent, codex);
		assertThat(reader.get(agent, AssetType.SKILL, "shared", AssetTarget.CODEX).files())
			.containsExactly(new AssetFile("SKILL.md", "코덱스"));
	}

}
