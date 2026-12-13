package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.annotations.Exports;
import com.google.gerrit.extensions.config.CapabilityDefinition;
import com.google.inject.AbstractModule;

public final class Module extends AbstractModule {
  /** Global capability required to use the endpoint; granted as "mcp-useMcp". */
  static final String USE_MCP = "useMcp";

  @Override
  protected void configure() {
    bind(CapabilityDefinition.class)
        .annotatedWith(Exports.named(USE_MCP))
        .toInstance(
            new CapabilityDefinition() {
              @Override
              public String getDescription() {
                return "Use MCP";
              }
            });
  }
}
