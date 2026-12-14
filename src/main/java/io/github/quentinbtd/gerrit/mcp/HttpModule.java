package io.github.quentinbtd.gerrit.mcp;

import com.google.inject.servlet.ServletModule;

public final class HttpModule extends ServletModule {
  @Override
  protected void configureServlets() {
    serve("/mcp").with(McpServlet.class);
    serve("/bundle").with(BundleServlet.class);
  }
}
