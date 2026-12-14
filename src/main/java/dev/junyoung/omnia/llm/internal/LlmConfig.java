package dev.junyoung.omnia.llm.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import dev.junyoung.omnia.llm.internal.adapter.LlmClientProperties;

/** LLM 호출 기본값(omnia.llm.timeout, max-retries)을 설정 프로퍼티로 등록한다. */
@Configuration
@EnableConfigurationProperties(LlmClientProperties.class)
class LlmConfig {
}
