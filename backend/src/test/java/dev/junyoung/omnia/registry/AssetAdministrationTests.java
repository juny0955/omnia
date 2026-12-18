package dev.junyoung.omnia.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.transaction.annotation.Transactional;

import dev.junyoung.omnia.TestcontainersConfiguration;

@ApplicationModuleTest
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("자산 등록·게시·접근 관리")
class AssetAdministrationTests {

	@Autowired
	AssetAdministration administration;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	AssetReader reader;

	private static List<AssetFile> files(String body) {
		return List.of(new AssetFile("SKILL.md", body));
	}

	private UUID register(String name, String body) {
		return administration.register(new RegisterAssetCommand(AssetType.SKILL, name, AssetTarget.COMMON, "설명", files(body)));
	}

	private int versionCount(UUID assetId) {
		return jdbc.sql("select count(*) from registry.asset_version where asset_id = :id")
			.param("id", assetId).query(Integer.class).single();
	}

	private int accessCount(UUID agentId, UUID assetId) {
		return jdbc.sql("select count(*) from registry.asset_access where machine_id = :agent and asset_id = :asset")
			.param("agent", agentId).param("asset", assetId).query(Integer.class).single();
	}

	@Test
	@DisplayName("자산을 등록하면 본문이 1번 버전으로 저장된다")
	void registerStoresFirstVersion() {
		UUID assetId = register("reg-first", "첫 본문");

		var row = jdbc.sql("select version, content from registry.asset_file where asset_id = :id")
			.param("id", assetId).query().singleRow();
		assertThat(row).containsEntry("version", 1).containsEntry("content", "첫 본문");
		var asset = jdbc.sql("select type, name, description from registry.asset where id = :id")
			.param("id", assetId).query().singleRow();
		assertThat(asset).containsEntry("type", "SKILL")
			.containsEntry("name", "reg-first")
			.containsEntry("description", "설명");
	}

	@Test
	@DisplayName("같은 타입에 같은 이름을 다시 등록하면 거부한다")
	void registerRejectsDuplicateName() {
		register("reg-dup", "본문");

		assertThatThrownBy(() -> register("reg-dup", "다른 본문"))
			.isInstanceOf(DuplicateAssetException.class);
	}

	@Test
	@DisplayName("새 본문을 게시하면 버전이 오르고 이전 버전은 남는다")
	void publishAddsVersion() {
		UUID assetId = register("pub-add", "v1");

		AssetPublishResult result = administration.publish(new PublishAssetCommand(assetId, files("v2")));

		assertThat(result).isEqualTo(new AssetPublishResult(2, true));
		List<String> bodies = jdbc.sql("select content from registry.asset_file where asset_id = :id order by version")
			.param("id", assetId).query(String.class).list();
		assertThat(bodies).containsExactly("v1", "v2");
	}

	@Test
	@DisplayName("최신 버전과 본문이 같으면 새 버전을 만들지 않는다")
	void publishSameBodyKeepsVersion() {
		UUID assetId = register("pub-same", "v1");
		administration.publish(new PublishAssetCommand(assetId, files("v2")));

		AssetPublishResult result = administration.publish(new PublishAssetCommand(assetId, files("v2")));

		assertThat(result).isEqualTo(new AssetPublishResult(2, false));
		assertThat(versionCount(assetId)).isEqualTo(2);
	}

	@Test
	@DisplayName("이전 버전 본문으로 되돌려 게시하면 새 버전이 된다")
	void publishOldBodyCreatesNewVersion() {
		UUID assetId = register("pub-back", "v1");
		administration.publish(new PublishAssetCommand(assetId, files("v2")));

		AssetPublishResult result = administration.publish(new PublishAssetCommand(assetId, files("v1")));

		assertThat(result).isEqualTo(new AssetPublishResult(3, true));
	}

	@Test
	@DisplayName("게시하면 자산의 수정 시각이 갱신되고 같은 본문이면 그대로다")
	void publishTouchesUpdatedAt() {
		UUID assetId = register("pub-touch", "v1");
		jdbc.sql("update registry.asset set created_at = created_at - interval '1 day', updated_at = updated_at - interval '1 day' where id = :id")
			.param("id", assetId).update();

		administration.publish(new PublishAssetCommand(assetId, files("v1")));
		assertThat(updatedAfterCreated(assetId)).isFalse();

		administration.publish(new PublishAssetCommand(assetId, files("v2")));
		assertThat(updatedAfterCreated(assetId)).isTrue();
	}

	private boolean updatedAfterCreated(UUID assetId) {
		return jdbc.sql("select updated_at > created_at from registry.asset where id = :id")
			.param("id", assetId).query(Boolean.class).single();
	}

	@Test
	@DisplayName("없는 자산에 게시하면 거부한다")
	void publishRejectsUnknownAsset() {
		assertThatThrownBy(() -> administration.publish(new PublishAssetCommand(UUID.randomUUID(), files("본문"))))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("목록은 최신 버전으로 이름 순 정렬해 돌려준다")
	void listReturnsLatestVersionsByName() {
		UUID beta = register("list-beta", "b1");
		UUID alpha = register("list-alpha", "a1");
		administration.publish(new PublishAssetCommand(alpha, files("a2")));

		List<AssetSummary> summaries = administration.list(AssetType.SKILL).stream()
			.filter(s -> s.name().startsWith("list-"))
			.toList();

		assertThat(summaries).containsExactly(
			new AssetSummary(alpha, AssetType.SKILL, "list-alpha", AssetTarget.COMMON, "설명", 2, false),
			new AssetSummary(beta, AssetType.SKILL, "list-beta", AssetTarget.COMMON, "설명", 1, false));
	}

	@Test
	@DisplayName("접근을 허용하고 회수할 수 있다")
	void grantAndRevokeAccess() {
		UUID assetId = register("acc-basic", "본문");
		UUID agentId = UUID.randomUUID();

		administration.grantAccess(agentId, assetId);
		assertThat(accessCount(agentId, assetId)).isEqualTo(1);

		administration.revokeAccess(agentId, assetId);
		assertThat(accessCount(agentId, assetId)).isZero();
	}

	@Test
	@DisplayName("이미 허용했거나 허용하지 않은 접근은 그대로 둔다")
	void accessChangesAreIdempotent() {
		UUID assetId = register("acc-idem", "본문");
		UUID agentId = UUID.randomUUID();

		administration.revokeAccess(agentId, assetId);
		administration.grantAccess(agentId, assetId);
		administration.grantAccess(agentId, assetId);

		assertThat(accessCount(agentId, assetId)).isEqualTo(1);
	}

	@Test
	@DisplayName("없는 자산의 접근은 바꿀 수 없다")
	void accessRejectsUnknownAsset() {
		UUID agentId = UUID.randomUUID();

		assertThatThrownBy(() -> administration.grantAccess(agentId, UUID.randomUUID()))
			.isInstanceOf(AssetNotFoundException.class);
		assertThatThrownBy(() -> administration.revokeAccess(agentId, UUID.randomUUID()))
			.isInstanceOf(AssetNotFoundException.class);
	}

	@Test
	@DisplayName("한 에이전트의 접근 회수는 다른 에이전트에 영향이 없다")
	void revokeAffectsOnlyThatAgent() {
		UUID assetId = register("acc-other", "본문");
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		administration.grantAccess(first, assetId);
		administration.grantAccess(second, assetId);

		administration.revokeAccess(first, assetId);

		assertThat(accessCount(first, assetId)).isZero();
		assertThat(accessCount(second, assetId)).isEqualTo(1);
	}

	@Test
	@DisplayName("접근 목록은 허용된 에이전트를 허용한 순서대로 돌려준다")
	void listsAccessInGrantOrder() {
		UUID assetId = register("acc-list", "본문");
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		administration.grantAccess(first, assetId);
		jdbc.sql("update registry.asset_access set created_at = created_at - interval '1 hour' where asset_id = :id")
			.param("id", assetId).update();
		administration.grantAccess(second, assetId);

		var grants = administration.listAccess(assetId);

		assertThat(grants).extracting(AssetAccessGrant::machineId).containsExactly(first, second);
		assertThat(grants).allSatisfy(grant -> assertThat(grant.grantedAt()).isNotNull());
	}

	@Test
	@DisplayName("회수한 에이전트는 접근 목록에서 빠지고 접근이 없으면 목록이 비어 있다")
	void accessListReflectsRevoke() {
		UUID assetId = register("acc-list-revoke", "본문");
		UUID agentId = UUID.randomUUID();
		assertThat(administration.listAccess(assetId)).isEmpty();

		administration.grantAccess(agentId, assetId);
		administration.revokeAccess(agentId, assetId);

		assertThat(administration.listAccess(assetId)).isEmpty();
	}

	@Test
	@DisplayName("없는 자산의 접근 목록은 조회할 수 없다")
	void accessListRejectsUnknownAsset() {
		assertThatThrownBy(() -> administration.listAccess(UUID.randomUUID()))
			.isInstanceOf(AssetNotFoundException.class);
	}
	@Test
	@DisplayName("지침 게시도 파일 형식을 검증한다")
	void validatesInstructionPublication() {
		UUID id = administration.register(new RegisterAssetCommand(AssetType.INSTRUCTION, "instruction-publish", AssetTarget.COMMON, null,
			List.of(new AssetFile("INSTRUCTION.md", "v1"))));
		assertThat(administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("INSTRUCTION.md", "v2")))))
			.isEqualTo(new AssetPublishResult(2, true));
		for (var invalid : AssetCommandTests.invalidInstructions()) {
			assertThatThrownBy(() -> administration.publish(new PublishAssetCommand(id, invalid))).isInstanceOf(IllegalArgumentException.class);
		}
		assertThat(versionCount(id)).isEqualTo(2);
	}
	@Test
	@DisplayName("훅 게시도 파일 형식을 검증한다")
	void validatesHookPublication() {
		UUID id = administration.register(new RegisterAssetCommand(AssetType.HOOK, "hook-publish", AssetTarget.CLAUDE_CODE, null,
			List.of(new AssetFile("hooks.json", "{}"))));
		assertThat(administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("hooks.json", "{\"Stop\":[{\"hooks\":[{\"type\":\"agent\",\"prompt\":\"x\"}]}]}")))))
			.isEqualTo(new AssetPublishResult(2, true));
		assertThatThrownBy(() -> administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("hooks.json", "{\"Stop\":[]}")))))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(versionCount(id)).isEqualTo(2);
	}

	@Test
	@DisplayName("플러그인 새 버전에도 형식을 검증한다")
	void validatesPluginPublication() {
		String json = "{\"marketplace\":{\"name\":\"market\",\"source\":\"owner/repo\"},\"plugin\":\"tool\"}";
		UUID id = administration.register(new RegisterAssetCommand(AssetType.PLUGIN, "plugin-publish", AssetTarget.CODEX, null,
			List.of(new AssetFile("plugin.json", json))));
		assertThatThrownBy(() -> administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("plugin.json", "{}")))))
			.isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("invalid plugin:");
		assertThat(administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("plugin.json", json.replace("owner/repo", "owner/repo#v2"))))).created()).isTrue();
	}

	@Test
	@DisplayName("Codex 훅 새 버전에도 대상 규칙을 적용한다")
	void validatesCodexHookPublish() {
		UUID id = administration.register(new RegisterAssetCommand(AssetType.HOOK, "codex-publish", AssetTarget.CODEX, null,
			List.of(new AssetFile("hooks.json", "{}"))));
		assertThatThrownBy(() -> administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("hooks.json",
			"{\"Stop\":[{\"hooks\":[{\"type\":\"prompt\",\"prompt\":\"x\"}]}]}")))))
			.isInstanceOf(IllegalArgumentException.class).hasMessageContaining(".type");
		assertThat(administration.publish(new PublishAssetCommand(id, List.of(new AssetFile("hooks.json",
			"{\"Stop\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"x\"}]}]}")))).created()).isTrue();
	}

	@Test
	@DisplayName("자산을 삭제하면 버전과 파일과 접근 권한도 삭제된다")
	void deletesAssetAndRelatedRows() {
		UUID assetId = register("delete-asset", "v1");
		UUID machineId = UUID.randomUUID();
		administration.publish(new PublishAssetCommand(assetId, files("v2")));
		administration.grantAccess(machineId, assetId);
		assertThat(reader.list(machineId, AssetType.SKILL)).extracting(AssetSummary::id).contains(assetId);

		administration.delete(assetId);

		assertThat(versionCount(assetId)).isZero();
		assertThat(accessCount(machineId, assetId)).isZero();
		assertThat(jdbc.sql("select count(*) from registry.asset_file where asset_id = :id")
			.param("id", assetId).query(Integer.class).single()).isZero();
		assertThat(reader.list(machineId, AssetType.SKILL)).extracting(AssetSummary::id).doesNotContain(assetId);
	}

}
