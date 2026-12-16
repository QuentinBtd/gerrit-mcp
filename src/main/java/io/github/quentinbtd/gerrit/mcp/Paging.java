package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Builds list results that stay valid JSON within the configured limits. */
final class Paging {
  /**
   * Upper bound of the JSON around the items: field names, truncated, next_start and the
   * non_visible_changes of changes_submitted_together.
   */
  private static final int ENVELOPE_BYTES = 96;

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

  /**
   * Pages a complete in-memory list: at most plugin.mcp.maxResults items from {@code start}, each
   * converted by {@code render} to the value to serialize. Only the returned page is rendered.
   */
  static <T> JsonObject slice(
      McpConfig config, String field, List<T> all, int start, Function<T, ?> render) {
    int from = Math.min(start, all.size());
    int to = from + Math.min(config.maxResults, all.size() - from);
    List<Object> items = new ArrayList<>();
    for (T item : all.subList(from, to)) {
      items.add(render.apply(item));
    }
    return page(config, field, items, from, to < all.size());
  }

  /** The limit to ask Gerrit for: one entry more than a page, to learn whether entries remain. */
  static int probeLimit(McpConfig config) {
    return Math.min(config.maxResults, Integer.MAX_VALUE - 1) + 1;
  }

  /** Pages what Gerrit returned from {@code start} when asked for {@link #probeLimit}. */
  static JsonObject probed(McpConfig config, String field, List<?> found, int start) {
    boolean more = found.size() > config.maxResults;
    return page(config, field, more ? found.subList(0, config.maxResults) : found, start, more);
  }

  private Paging() {}
}
