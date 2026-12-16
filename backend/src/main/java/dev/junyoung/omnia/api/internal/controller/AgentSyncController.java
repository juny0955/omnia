package dev.junyoung.omnia.api.internal.controller;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.junyoung.omnia.agent.authentication.AuthenticatedAgent;
import dev.junyoung.omnia.agent.directory.AgentDirectory;
import dev.junyoung.omnia.registry.AssetContent;
import dev.junyoung.omnia.registry.AssetReader;
import dev.junyoung.omnia.registry.AssetTarget;
import dev.junyoung.omnia.registry.AssetType;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
class AgentSyncController {

 private final AgentDirectory directory;
 private final AssetReader assets;

 record Identity(UUID id, String name) {}
 record Summary(UUID id, AssetType type, String name, AssetTarget target, int version) {}

 @GetMapping("/me")
 Identity me(@AuthenticationPrincipal AuthenticatedAgent agent) {
  var profile = directory.find(agent.agentId()).orElseThrow();
  return new Identity(profile.id(), profile.name());
 }

 @GetMapping("/assets")
 List<Summary> assets(@AuthenticationPrincipal AuthenticatedAgent agent) {
  return Arrays.stream(AssetType.values()).flatMap(type -> assets.list(agent.agentId(), type).stream())
   .map(a -> new Summary(a.id(), a.type(), a.name(), a.target(), a.version())).toList();
 }

 @GetMapping("/assets/{id}")
 AssetContent asset(@AuthenticationPrincipal AuthenticatedAgent agent, @PathVariable UUID id) {
  return assets.getById(agent.agentId(), id);
 }
}
