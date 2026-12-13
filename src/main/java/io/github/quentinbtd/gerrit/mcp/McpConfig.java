package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.annotations.PluginName;
import com.google.gerrit.server.config.PluginConfig;
import com.google.gerrit.server.config.PluginConfigFactory;
import com.google.inject.Inject;
import com.google.inject.Singleton;

/** The plugin.mcp section of gerrit.config, read when the plugin starts. */
@Singleton
final class McpConfig {
  final boolean enabled;
  final int maxResults;
  final int maxDiffBytes;

  @Inject
  McpConfig(PluginConfigFactory factory, @PluginName String pluginName) {
    PluginConfig config = factory.getFromGerritConfig(pluginName);
    enabled = config.getBoolean("enabled", true);
    maxResults = Math.max(1, config.getInt("maxResults", 50));
    maxDiffBytes = Math.max(1, config.getInt("maxDiffBytes", 200_000));
  }

  McpConfig(boolean enabled, int maxResults, int maxDiffBytes) {
    this.enabled = enabled;
    this.maxResults = maxResults;
    this.maxDiffBytes = maxDiffBytes;
  }
}
