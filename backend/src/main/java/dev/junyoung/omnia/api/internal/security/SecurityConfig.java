package dev.junyoung.omnia.api.internal.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import dev.junyoung.omnia.agent.authentication.AgentAuthentication;
import dev.junyoung.omnia.agent.machine.Machines;
import dev.junyoung.omnia.api.internal.admin.AdminTokenStore;
import jakarta.servlet.DispatcherType;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig {

	// 화면 경로는 frontend/src/layout/pages.ts와 맞춘다.
	private static final String[] DASHBOARD_PATHS = {
		"/", "/index.html", "/assets/**",
		"/machines", "/inbox", "/curation", "/knowledge", "/knowledge/*", "/projects", "/projects/*",
		"/tags", "/agents", "/registry", "/runtime", "/memory",
		"/executions", "/models", "/monitoring", "/settings"
	};

	// 필터를 빈으로 만들면 서블릿 컨테이너에도 따로 등록되어 두 번 실행된다.
	@Bean
	SecurityFilterChain filterChain(HttpSecurity http, AgentAuthentication authentication, AdminTokenStore adminTokens, Machines machines, @Value("${omnia.version:dev}") String version) {
		return http
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(requests -> requests
				.requestMatchers(HttpMethod.POST, "/api/admin/login").permitAll()
				.requestMatchers("/api/machine/**").hasRole("MACHINE")
				.requestMatchers("/mcp/**").hasRole(AgentAuthenticationToken.ROLE)
				.requestMatchers("/api/admin/**").hasRole(AdminAuthenticationToken.ROLE)
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.GET, DASHBOARD_PATHS).permitAll()
				.anyRequest().authenticated())
			.exceptionHandling(handling -> handling.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.addFilterBefore(new MachineVersionFilter(version), AuthorizationFilter.class)
			.addFilterBefore(new BearerTokenFilter(authentication, adminTokens, machines), AuthorizationFilter.class)
			.build();
	}
}
