package dev.junyoung.omnia.mcp.internal;

import java.util.List;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;

@Configuration(proxyBeanMethods = false)
class ToolErrorConfiguration {

	// Spring AI는 원인이 없는 예외도 자신을 최하위 원인으로 붙인다.
	@Bean
	static BeanPostProcessor toolErrorPostProcessor() {
		return new BeanPostProcessor() {
			@Override
			public Object postProcessAfterInitialization(Object bean, String beanName) {
				if (!beanName.equals("toolSpecs") || !(bean instanceof List<?> specs)) return bean;
				return specs.stream().map(spec -> wrap((SyncToolSpecification) spec)).toList();
			}
		};
	}

	private static SyncToolSpecification wrap(SyncToolSpecification spec) {
		return new SyncToolSpecification(spec.tool(), (context, request) -> {
			CallToolResult result = spec.callHandler().apply(context, request);
			if (!Boolean.TRUE.equals(result.isError()) || result.content().size() != 1
				|| !(result.content().get(0) instanceof TextContent content)) return result;
			String text = content.text();
			int separator = text.length() - System.lineSeparator().length();
			if (separator < 0 || separator % 2 != 0) return result;
			int half = separator / 2;
			if (!text.substring(half, half + System.lineSeparator().length()).equals(System.lineSeparator())
				|| !text.substring(0, half).equals(text.substring(half + System.lineSeparator().length()))) return result;
			return new CallToolResult(List.of(new TextContent(content.annotations(), text.substring(0, half), content.meta())),
				result.isError(), result.structuredContent(), result.meta());
		});
	}
}
