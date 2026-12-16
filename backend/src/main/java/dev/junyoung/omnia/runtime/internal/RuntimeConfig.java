package dev.junyoung.omnia.runtime.internal;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** runtime 모듈의 스케줄링 활성화와 스케줄러가 쓰는 설정 빈. */
@Configuration
@EnableScheduling
class RuntimeConfig {

	/** 스케줄이 도래한 실행을 각자 가상 스레드에서 돌린다. */
	@Bean(destroyMethod = "shutdown")
	ExecutorService schedulerExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}
}
