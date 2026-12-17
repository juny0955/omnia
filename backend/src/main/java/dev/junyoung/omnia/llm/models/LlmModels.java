package dev.junyoung.omnia.llm.models;

import java.util.UUID;

import org.springframework.ai.chat.client.ChatClient;

import dev.junyoung.omnia.crypto.MasterKeyNotConfiguredException;
import dev.junyoung.omnia.llm.administration.exception.ModelNotFoundException;

public interface LlmModels {

	/**
	 * 등록된 모델로 호출하는 ChatClient를 돌려준다. 같은 모델은 재사용하고,
	 * 모델이나 provider 설정이 바뀌면 다시 만든다.
	 *
	 * @throws ModelNotFoundException 모델이 없을 때
	 * @throws ModelUnavailableException 모델이나 provider가 비활성일 때
	 * @throws MasterKeyNotConfiguredException 마스터 키가 설정되지 않았을 때
	 */
	ChatClient chatClient(UUID modelId);

	/**
	 * 모델의 식별자 문자열(예: deepseek-chat)을 돌려준다. 활성 여부는 보지 않는다.
	 *
	 * @throws ModelNotFoundException 모델이 없을 때
	 */
	String modelIdentifier(UUID modelId);
}
