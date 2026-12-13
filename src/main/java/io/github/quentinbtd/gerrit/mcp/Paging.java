package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;

/** Builds list results that stay valid JSON within the configured limits. */
final class Paging {
  /** Upper bound of the JSON around the items: field names, truncated and next_start. */
  private static final int ENVELOPE_BYTES = 64;

  /**
   * Returns {@code {"<field>": [...]}} with the whole items that fit in plugin.mcp.maxDiffBytes,
   * plus {@code "truncated": true} and {@code "next_start"} when items remain. The first item is
   * always kept: an empty page could not make progress.
   *
   * @param items the items from position {@code start} on, at most one page of them
   * @param more whether items exist beyond {@code items}
   */
  static JsonObject page(McpConfig config, String field, List<?> items, int start, boolean more) {
    JsonArray kept = new JsonArray();
    int bytes = ENVELOPE_BYTES;
    for (Object item : items) {
      JsonElement json = Tool.GSON.toJsonTree(item);
      // Measured with the serializer of the final result: it escapes more than toString().
      bytes += Tool.GSON.toJson(json).getBytes(UTF_8).length + 1;
      if (bytes > config.maxDiffBytes && !kept.isEmpty()) {
        more = true;
        break;
      }
      kept.add(json);
    }
    JsonObject result = new JsonObject();
    result.add(field, kept);
    if (more) {
      result.addProperty("truncated", true);
      result.addProperty("next_start", start + kept.size());
    }
    return result;
  }

  /** Pages a complete in-memory list: at most plugin.mcp.maxResults items from {@code start}. */
  static JsonObject slice(McpConfig config, String field, List<?> all, int start) {
    int from = Math.min(start, all.size());
    int to = Math.min(all.size(), from + config.maxResults);
    return page(config, field, all.subList(from, to), from, to < all.size());
  }

  private Paging() {}
}
