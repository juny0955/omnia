package dev.junyoung.omnia.llm.internal.adapter;

/** ChatModel 생성에 필요한 연결 정보. baseUrl이 없으면 제공자 기본 주소를 쓴다. */
public record AdapterConfig(String baseUrl, String apiKey, String modelIdentifier) {

	@Override
	public String toString() {
		return "AdapterConfig[baseUrl=" + baseUrl + ", modelIdentifier=" + modelIdentifier + "]";
	}
}
