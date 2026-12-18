package dev.junyoung.omnia.mcp.internal;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.telemetry.McpCall;
import dev.junyoung.omnia.telemetry.McpCallRecorder;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class ToolErrorConfiguration {

	// Spring AI는 원인이 없는 예외도 자신을 최하위 원인으로 붙인다.
	@Bean
	static BeanPostProcessor toolErrorPostProcessor(ObjectProvider<McpCallRecorder> recorder) {
		return new BeanPostProcessor() {
			@Override
			public Object postProcessAfterInitialization(Object bean, String beanName) {
				if (!beanName.equals("toolSpecs") || !(bean instanceof List<?> specs)) return bean;
				return specs.stream().map(spec -> wrap((SyncToolSpecification) spec, recorder)).toList();
			}
		};
	}

	private static SyncToolSpecification wrap(SyncToolSpecification spec, ObjectProvider<McpCallRecorder> recorder) {
		JsonMapper json = new JsonMapper();
		return new SyncToolSpecification(spec.tool(), (context, request) -> {
			Instant started = Instant.now();
			long startNanos = System.nanoTime();
			ToolObservation.State previous = ToolObservation.CURRENT.get();
			ToolObservation.State state = new ToolObservation.State();
			ToolObservation.CURRENT.set(state);
			CallToolResult result;
			try {
				result = spec.callHandler().apply(context, request);
			} finally {
				if (previous == null) ToolObservation.CURRENT.remove();
				else ToolObservation.CURRENT.set(previous);
			}
			result = deduplicate(result);
			try {
				var authentication = SecurityContextHolder.getContext().getAuthentication();
				UUID agentId = authentication != null && authentication.getPrincipal() instanceof AuthenticatedAgent agent
					? agent.agentId() : null;
				McpCall.Status status = state.error instanceof AccessDeniedException ? McpCall.Status.DENIED
					: state.error != null || Boolean.TRUE.equals(result.isError()) ? McpCall.Status.FAILED : McpCall.Status.SUCCEEDED;
				int responseBytes = responseBytes(result, json);
				recorder.getObject().record(new McpCall(spec.tool().name(), agentId, status,
					state.error == null ? null : state.error.getClass().getSimpleName(),
					(System.nanoTime() - startNanos) / 1_000_000,
					json.writeValueAsBytes(request.arguments()).length, responseBytes, state.count, started));
			} catch (Exception ignored) {
			}
			return result;
		});
	}

	static int responseBytes(CallToolResult result, JsonMapper json) {
		if (result.structuredContent() != null) return json.writeValueAsBytes(result.structuredContent()).length;
		return result.content().stream().filter(TextContent.class::isInstance)
			.map(TextContent.class::cast).mapToInt(c -> c.text().getBytes(StandardCharsets.UTF_8).length).sum();
	}

	private static CallToolResult deduplicate(CallToolResult result) {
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
	}
}
