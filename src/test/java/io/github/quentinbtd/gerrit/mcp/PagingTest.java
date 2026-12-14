package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PagingTest {
  private static final List<String> ITEMS = List.of("a", "b", "c", "d", "e");

  @Test
  public void slicesByCount() {
    McpConfig config = new McpConfig(true, 2, 1000);
    assertThat(Paging.slice(config, "items", ITEMS, 0, s -> s).toString())
        .isEqualTo("{\"items\":[\"a\",\"b\"],\"truncated\":true,\"next_start\":2}");
    assertThat(Paging.slice(config, "items", ITEMS, 4, s -> s).toString())
        .isEqualTo("{\"items\":[\"e\"]}");
    assertThat(Paging.slice(config, "items", ITEMS, 9, s -> s).toString())
        .isEqualTo("{\"items\":[]}");
  }

  @Test
  public void hugeCountLimitDoesNotOverflow() {
    McpConfig config = new McpConfig(true, Integer.MAX_VALUE, 1000);
    assertThat(Paging.slice(config, "items", ITEMS, 3, s -> s).toString())
        .isEqualTo("{\"items\":[\"d\",\"e\"]}");
  }

  @Test
  public void keepsWholeItemsWithinTheByteLimitAndAtLeastOne() {
    // The envelope reserve is 96 bytes and each item costs 4 ("x" quoted, plus a comma).
    McpConfig config = new McpConfig(true, 50, 96 + 8);
    assertThat(Paging.slice(config, "items", ITEMS, 1, s -> s).toString())
        .isEqualTo("{\"items\":[\"b\",\"c\"],\"truncated\":true,\"next_start\":3}");
    McpConfig tiny = new McpConfig(true, 50, 1);
    assertThat(Paging.slice(tiny, "items", ITEMS, 0, s -> s).toString())
        .isEqualTo("{\"items\":[\"a\"],\"truncated\":true,\"next_start\":1}");
  }

  @Test
  public void rendersOnlyTheReturnedPage() {
    List<String> rendered = new ArrayList<>();
    Paging.slice(
        new McpConfig(true, 2, 1000),
        "items",
        ITEMS,
        2,
        s -> {
          rendered.add(s);
          return s;
        });
    assertThat(rendered).containsExactly("c", "d");
  }
}
