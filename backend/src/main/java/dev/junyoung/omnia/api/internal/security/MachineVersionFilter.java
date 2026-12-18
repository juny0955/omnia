package dev.junyoung.omnia.api.internal.security;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

class MachineVersionFilter extends OncePerRequestFilter {

	// 머신 API나 자산 형식이 기존 CLI와 호환되지 않을 때만 올린다.
	private static final String MIN_CLI_VERSION = "v0.9.0";
	private final String serverVersion;

	MachineVersionFilter(String serverVersion) {
		this.serverVersion = serverVersion;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws ServletException, IOException {
		String path = request.getRequestURI().substring(request.getContextPath().length());
		if (path.equals("/api/machine") || path.startsWith("/api/machine/")) {
			response.setHeader("X-Omnia-Server-Version", serverVersion);
			response.setHeader("X-Omnia-Min-Cli-Version", MIN_CLI_VERSION);
		}
		chain.doFilter(request, response);
	}
}
