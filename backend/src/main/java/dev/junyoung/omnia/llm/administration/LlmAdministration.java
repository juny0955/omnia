package dev.junyoung.omnia.llm.administration;

import java.util.List;
import java.util.UUID;

import dev.junyoung.omnia.crypto.MasterKeyNotConfiguredException;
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

public interface LlmAdministration {

	/**
	 * provider를 등록하고 API 키를 암호화해 저장한다.
	 *
	 * @throws DuplicateProviderException 같은 이름이 이미 있을 때
	 * @throws MasterKeyNotConfiguredException 마스터 키가 설정되지 않았을 때
	 */
	UUID registerProvider(RegisterProviderCommand command);

	/** provider를 이름 순으로 돌려준다. API 키는 끝 4자리만 보인다. */
	List<ProviderSummary> listProviders();

	/**
	 * provider의 이름, 주소, 활성 여부를 바꾼다.
	 *
	 * @throws ProviderNotFoundException provider가 없을 때
	 * @throws DuplicateProviderException 같은 이름이 이미 있을 때
	 */
	void updateProvider(UpdateProviderCommand command);

	/**
	 * API 키를 교체한다.
	 *
	 * @throws ProviderNotFoundException provider가 없을 때
	 * @throws MasterKeyNotConfiguredException 마스터 키가 설정되지 않았을 때
	 */
	void replaceApiKey(UUID providerId, String apiKey);

	/**
	 * provider를 삭제한다.
	 *
	 * @throws ProviderNotFoundException provider가 없을 때
	 * @throws ProviderInUseException 모델이 남아 있을 때
	 */
	void deleteProvider(UUID providerId);

	/**
	 * provider에 모델을 등록한다.
	 *
	 * @throws ProviderNotFoundException provider가 없을 때
	 * @throws DuplicateModelException 같은 provider에 같은 모델이 이미 있을 때
	 */
	UUID registerModel(RegisterModelCommand command);

	/**
	 * provider의 모델을 식별자 순으로 돌려준다.
	 *
	 * @throws ProviderNotFoundException provider가 없을 때
	 */
	List<ModelSummary> listModels(UUID providerId);

	/**
	 * 모델 식별자와 활성 여부를 바꾼다.
	 *
	 * @throws ModelNotFoundException 모델이 없을 때
	 * @throws DuplicateModelException 같은 provider에 같은 모델이 이미 있을 때
	 */
	void updateModel(UpdateModelCommand command);

	/**
	 * @throws ModelNotFoundException 모델이 없을 때
	 */
	void deleteModel(UUID modelId);
}
