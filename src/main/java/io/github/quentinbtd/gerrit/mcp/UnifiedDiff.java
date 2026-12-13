package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.common.DiffInfo;
import com.google.gerrit.extensions.common.DiffInfo.ContentEntry;
import java.util.List;

/**
 * Renders Gerrit's DiffInfo as a unified diff. Gerrit's own patch endpoint is not used: it refuses
 * merge and root commits and treats the path as a filter that can match several files.
 */
final class UnifiedDiff {
  /** Unchanged lines shown around each change, as git does by default. */
  private static final int CONTEXT = 3;

  static String render(DiffInfo diff) {
    StringBuilder out = new StringBuilder();
    if (diff.diffHeader != null) {
      for (String line : diff.diffHeader) {
        out.append(line).append('\n');
      }
    }
    if (Boolean.TRUE.equals(diff.binary)) {
      return out.append("Binary files differ\n").toString();
    }
    List<ContentEntry> content = diff.content == null ? List.of() : diff.content;
    Hunk hunk = null;
    int a = 1; // next line of the old file
    int b = 1; // next line of the new file
    for (int i = 0; i < content.size(); i++) {
      ContentEntry entry = content.get(i);
      boolean last = i == content.size() - 1;
      if (entry.skip != null) {
        hunk = flush(out, hunk);
        a += entry.skip;
        b += entry.skip;
      } else if (entry.ab != null) {
        List<String> ab = lines(entry.ab, last);
        int size = ab.size();
        int shown = 0;
        if (hunk != null) {
          // Trailing context; a short gap between two changes stays in the same hunk.
          shown = last || size > 2 * CONTEXT ? Math.min(size, CONTEXT) : size;
          hunk.add(' ', ab.subList(0, shown));
          if (shown < size || last) {
            hunk = flush(out, hunk);
          }
        }
        if (hunk == null && !last) {
          // Leading context of the next hunk.
          int from = Math.max(shown, size - CONTEXT);
          hunk = new Hunk(a + from, b + from);
          hunk.add(' ', ab.subList(from, size));
        }
        a += size;
        b += size;
      } else {
        if (hunk == null) {
          hunk = new Hunk(a, b);
        }
        if (entry.a != null) {
          hunk.add('-', lines(entry.a, last));
          a += entry.a.size();
        }
        if (entry.b != null) {
          hunk.add('+', lines(entry.b, last));
          b += entry.b.size();
        }
      }
    }
    flush(out, hunk);
    return out.toString();
  }

  /**
   * Gerrit splits content on newlines, so a file ending with one has a last, empty line: drop it
   * from the last entry instead of rendering a line that does not exist.
   */
  private static List<String> lines(List<String> lines, boolean lastEntry) {
    boolean phantom = lastEntry && !lines.isEmpty() && lines.get(lines.size() - 1).isEmpty();
    return phantom ? lines.subList(0, lines.size() - 1) : lines;
  }

  private static Hunk flush(StringBuilder out, Hunk hunk) {
    if (hunk != null && hunk.changed) {
      out.append("@@ -")
          .append(range(hunk.startA, hunk.countA))
          .append(" +")
          .append(range(hunk.startB, hunk.countB))
          .append(" @@\n")
          .append(hunk.lines);
    }
    return null;
  }

  /** An empty range is anchored on the line before it, as in git. */
  private static String range(int start, int count) {
    return (count == 0 ? start - 1 : start) + "," + count;
  }

  private static final class Hunk {
    final int startA;
    final int startB;
    final StringBuilder lines = new StringBuilder();
    int countA;
    int countB;
    boolean changed;

    Hunk(int startA, int startB) {
      this.startA = startA;
      this.startB = startB;
    }

    void add(char kind, List<String> text) {
      for (String line : text) {
        lines.append(kind).append(line).append('\n');
      }
      countA += kind == '+' ? 0 : text.size();
      countB += kind == '-' ? 0 : text.size();
      changed |= kind != ' ';
    }
  }

  private UnifiedDiff() {}
}
