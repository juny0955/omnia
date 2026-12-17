package dev.junyoung.omnia.llm.administration;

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
import dev.junyoung.omnia.llm.ApiType;
import dev.junyoung.omnia.llm.administration.command.RegisterModelCommand;
import dev.junyoung.omnia.llm.administration.command.RegisterProviderCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateModelCommand;
import dev.junyoung.omnia.llm.administration.command.UpdateProviderCommand;
import dev.junyoung.omnia.llm.administration.exception.DuplicateModelException;
import dev.junyoung.omnia.llm.administration.exception.DuplicateProviderException;
import dev.junyoung.omnia.llm.administration.exception.ModelNotFoundException;
import dev.junyoung.omnia.llm.administration.exception.ProviderInUseException;
import dev.junyoung.omnia.llm.administration.exception.ProviderNotFoundException;
import dev.junyoung.omnia.llm.administration.summary.ModelSummary;
import dev.junyoung.omnia.llm.administration.summary.ProviderSummary;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(TestcontainersConfiguration.class)
@Transactional
@DisplayName("LLM provider·모델 관리")
class LlmAdministrationTests {

	@Autowired
	LlmAdministration administration;

	@Autowired
	JdbcClient jdbc;

	private UUID provider(String name, String apiKey) {
		return administration.registerProvider(
			new RegisterProviderCommand(name, ApiType.OPENAI_COMPATIBLE, "https://api.example.com/v1", apiKey));
	}

	private ProviderSummary find(UUID id) {
		return administration.listProviders().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
	}

	@Test
	@DisplayName("provider를 등록하면 API 키는 암호문으로 저장되고 목록에는 끝 4자리만 보인다")
	void registerMasksKey() {
		UUID id = provider("reg-masked", "sk-plain-secret-1234");

		ProviderSummary summary = find(id);
		assertThat(summary.name()).isEqualTo("reg-masked");
		assertThat(summary.apiType()).isEqualTo(ApiType.OPENAI_COMPATIBLE);
		assertThat(summary.baseUrl()).isEqualTo("https://api.example.com/v1");
		assertThat(summary.enabled()).isTrue();
		assertThat(summary.maskedApiKey()).isEqualTo("****1234");
		byte[] stored = jdbc.sql("select api_key from llm.provider where id = :id")
			.param("id", id).query(byte[].class).single();
		assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("sk-plain");
	}

	@Test
	@DisplayName("키가 없거나 공백이면 NULL로 저장하고 표시한다")
	void registerWithoutKey() {
		for (String key : new String[] {null, "", "  "}) {
			UUID id = provider("no-key-" + UUID.randomUUID(), key);
			assertThat(find(id).maskedApiKey()).isNull();
			assertThat(jdbc.sql("select api_key is null from llm.provider where id = :id")
				.param("id", id).query(Boolean.class).single()).isTrue();
		}
	}

	@Test
	@DisplayName("키 교체는 빈 값을 거부한다")
	void replaceKeyRejectsBlank() {
		UUID id = provider("key-blank", "sk-old-key-1111");
		for (String key : new String[] {null, "", "  "}) {
			assertThatThrownBy(() -> administration.replaceApiKey(id, key)).isInstanceOf(IllegalArgumentException.class);
		}
		assertThat(find(id).maskedApiKey()).isEqualTo("****1111");
	}

	@Test
	@DisplayName("짧은 키는 끝자리도 보이지 않는다")
	void shortKeyFullyMasked() {
		assertThat(find(provider("reg-short", "abcd1234")).maskedApiKey()).isEqualTo("****");
	}

	@Test
	@DisplayName("같은 이름의 provider는 등록할 수 없다")
	void duplicateProviderName() {
		provider("dup-provider", "sk-aaaaaaaaaa");

		assertThatThrownBy(() -> provider("dup-provider", "sk-bbbbbbbbbb"))
			.isInstanceOf(DuplicateProviderException.class);
	}

	@Test
	@DisplayName("provider의 이름, 주소, 활성 여부를 바꾼다")
	void updateProvider() {
		UUID id = provider("upd-before", "sk-aaaaaaaaaa");

		administration.updateProvider(new UpdateProviderCommand(id, "upd-after", null, false));

		ProviderSummary summary = find(id);
		assertThat(summary.name()).isEqualTo("upd-after");
		assertThat(summary.baseUrl()).isNull();
		assertThat(summary.enabled()).isFalse();
		assertThat(summary.maskedApiKey()).isEqualTo("****aaaa");
	}

	@Test
	@DisplayName("없는 provider를 수정하거나 키를 교체하면 거부한다")
	void unknownProvider() {
		UUID unknown = UUID.randomUUID();

		assertThatThrownBy(() -> administration.updateProvider(new UpdateProviderCommand(unknown, "x", null, true)))
			.isInstanceOf(ProviderNotFoundException.class);
		assertThatThrownBy(() -> administration.replaceApiKey(unknown, "sk-new-key-0000"))
			.isInstanceOf(ProviderNotFoundException.class);
		assertThatThrownBy(() -> administration.deleteProvider(unknown))
			.isInstanceOf(ProviderNotFoundException.class);
	}

	@Test
	@DisplayName("provider 이름을 다른 provider와 같게 바꿀 수 없다")
	void updateToDuplicateName() {
		provider("upd-dup-a", "sk-aaaaaaaaaa");
		UUID other = provider("upd-dup-b", "sk-bbbbbbbbbb");

		assertThatThrownBy(() -> administration.updateProvider(new UpdateProviderCommand(other, "upd-dup-a", null, true)))
			.isInstanceOf(DuplicateProviderException.class);
	}

	@Test
	@DisplayName("API 키를 교체하면 목록의 끝 4자리가 바뀐다")
	void replaceApiKey() {
		UUID id = provider("key-replace", "sk-old-key-1111");

		administration.replaceApiKey(id, "sk-new-key-2222");

		assertThat(find(id).maskedApiKey()).isEqualTo("****2222");
	}

	@Test
	@DisplayName("모델을 등록하고 수정하고 삭제한다")
	void modelLifecycle() {
		UUID providerId = provider("model-flow", "sk-aaaaaaaaaa");

		UUID modelId = administration.registerModel(new RegisterModelCommand(providerId, "deepseek-chat"));
		List<ModelSummary> listed = administration.listModels(providerId);
		assertThat(listed).singleElement().satisfies(m -> {
			assertThat(m.id()).isEqualTo(modelId);
			assertThat(m.modelIdentifier()).isEqualTo("deepseek-chat");
			assertThat(m.enabled()).isTrue();
		});

		administration.updateModel(new UpdateModelCommand(modelId, "deepseek-reasoner", false));
		assertThat(administration.listModels(providerId)).singleElement().satisfies(m -> {
			assertThat(m.modelIdentifier()).isEqualTo("deepseek-reasoner");
			assertThat(m.enabled()).isFalse();
		});

		administration.deleteModel(modelId);
		assertThat(administration.listModels(providerId)).isEmpty();
	}

	@Test
	@DisplayName("같은 provider에 같은 모델 식별자는 등록할 수 없다")
	void duplicateModel() {
		UUID providerId = provider("model-dup", "sk-aaaaaaaaaa");
		administration.registerModel(new RegisterModelCommand(providerId, "m1"));

		assertThatThrownBy(() -> administration.registerModel(new RegisterModelCommand(providerId, "m1")))
			.isInstanceOf(DuplicateModelException.class);
	}

	@Test
	@DisplayName("없는 provider에 모델을 등록하거나 없는 모델을 수정·삭제하면 거부한다")
	void unknownTargets() {
		assertThatThrownBy(() -> administration.registerModel(new RegisterModelCommand(UUID.randomUUID(), "m1")))
			.isInstanceOf(ProviderNotFoundException.class);
		assertThatThrownBy(() -> administration.listModels(UUID.randomUUID()))
			.isInstanceOf(ProviderNotFoundException.class);
		assertThatThrownBy(() -> administration.updateModel(new UpdateModelCommand(UUID.randomUUID(), "m1", true)))
			.isInstanceOf(ModelNotFoundException.class);
		assertThatThrownBy(() -> administration.deleteModel(UUID.randomUUID()))
			.isInstanceOf(ModelNotFoundException.class);
	}

	@Test
	@DisplayName("모델이 남아 있는 provider는 삭제할 수 없고 비우면 삭제된다")
	void deleteProvider() {
		UUID providerId = provider("delete-flow", "sk-aaaaaaaaaa");
		UUID modelId = administration.registerModel(new RegisterModelCommand(providerId, "m1"));

		assertThatThrownBy(() -> administration.deleteProvider(providerId))
			.isInstanceOf(ProviderInUseException.class);

		administration.deleteModel(modelId);
		administration.deleteProvider(providerId);
		assertThat(administration.listProviders()).noneMatch(p -> p.id().equals(providerId));
	}

	@Test
	@DisplayName("잘못된 입력은 명령 생성 시 거부한다")
	void invalidCommands() {
		var type = ApiType.OPENAI_COMPATIBLE;

		assertThatThrownBy(() -> new RegisterProviderCommand(" ", type, null, "sk-key"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProviderCommand("p", null, null, "sk-key"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProviderCommand("p", type, "ftp://example.com", "sk-key"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterProviderCommand("p", type, "not a url", "sk-key"))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RegisterModelCommand(UUID.randomUUID(), " "))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("명령의 문자열 표현에는 API 키가 들어 있지 않다")
	void commandToStringHidesKey() {
		var command = new RegisterProviderCommand("p", ApiType.OPENAI_COMPATIBLE, null, "sk-very-secret");

		assertThat(command.toString()).doesNotContain("sk-very-secret");
	}
}
