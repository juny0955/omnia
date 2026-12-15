package dev.junyoung.omnia.decision.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import dev.junyoung.omnia.decision.internal.jev.JevProperties;

@Configuration
@EnableConfigurationProperties(JevProperties.class)
class DecisionConfig {
}
