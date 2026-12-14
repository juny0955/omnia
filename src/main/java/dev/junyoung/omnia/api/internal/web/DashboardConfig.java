package dev.junyoung.omnia.api.internal.web;

import java.io.IOException;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

@Configuration
class DashboardConfig implements WebMvcConfigurer {

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/**")
			.addResourceLocations("classpath:/static/")
			.resourceChain(true)
			.addResolver(new PathResourceResolver() {
				@Override
				protected Resource getResource(String path, Resource location) throws IOException {
					Resource resource = super.getResource(path, location);
					if (resource != null || path.startsWith("api/") || path.startsWith("assets/")) {
						return resource;
					}
					// 화면 경로를 새로고침해도 SPA가 뜨게 한다.
					return super.getResource("index.html", location);
				}
			});
	}
}
