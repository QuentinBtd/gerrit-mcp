package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.common.DiffInfo;
import com.google.gerrit.extensions.common.DiffInfo.ContentEntry;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders Gerrit's DiffInfo as a unified diff. Gerrit's own patch endpoint is not used: it refuses
 * merge and root commits and treats the path as a filter that can match several files.
 *
 * <p>Gerrit splits file content on newlines, so the last line of a file that ends with a newline is
 * an empty string. That phantom line is never rendered; a file whose last line is not empty lacks
 * the final newline, which is marked as git does.
 */
final class UnifiedDiff {
  /** Unchanged lines shown around each change, as git does by default. */
  private static final int CONTEXT = 3;

  private static final String NO_NEWLINE = "\\ No newline at end of file\n";

  static String render(DiffInfo diff) {
    StringBuilder out = new StringBuilder();
    boolean saysBinary = false;
    if (diff.diffHeader != null) {
      for (String line : diff.diffHeader) {
        out.append(line).append('\n');
        saysBinary |= line.startsWith("Binary files");
      }
    }
    if (Boolean.TRUE.equals(diff.binary)) {
      return saysBinary ? out.toString() : out.append("Binary files differ\n").toString();
    }
    List<ContentEntry> content = endOnBothSides(diff.content == null ? List.of() : diff.content);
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
        List<String> ab = real(entry.ab, last);
        int size = ab.size();
        int shown = 0;
        if (hunk != null) {
          // Trailing context; a short gap between two changes stays in the same hunk.
          shown = last || size > 2 * CONTEXT ? Math.min(size, CONTEXT) : size;
          hunk.add(' ', ab.subList(0, shown), unterminated(entry.ab, last) && shown == size);
          if (shown < size || last) {
            hunk = flush(out, hunk);
          }
        }
        if (hunk == null && !last) {
          // Leading context of the next hunk.
          int from = Math.max(shown, size - CONTEXT);
          hunk = new Hunk(a + from, b + from);
          hunk.add(' ', ab.subList(from, size), false);
        }
        a += size;
        b += size;
      } else {
        if (hunk == null) {
          hunk = new Hunk(a, b);
        }
        if (entry.a != null) {
          hunk.add('-', real(entry.a, last), unterminated(entry.a, last));
          a += entry.a.size();
        }
        if (entry.b != null) {
          hunk.add('+', real(entry.b, last), unterminated(entry.b, last));
          b += entry.b.size();
        }
      }
    }
    flush(out, hunk);
    return out.toString();
  }

  /**
   * When the content ends with lines of one side only, the other side ends with the common line
   * before them. Moves that line into the last entry, as removed and added again, so that both
   * sides end in the last entry and their final newlines can be compared.
   */
  private static List<ContentEntry> endOnBothSides(List<ContentEntry> content) {
    int size = content.size();
    if (size < 2) {
      return content;
    }
    ContentEntry tail = content.get(size - 1);
    ContentEntry before = content.get(size - 2);
    boolean oneSided = tail.skip == null && tail.ab == null && (tail.a == null) != (tail.b == null);
    if (!oneSided || before.ab == null || before.ab.isEmpty()) {
      return content;
    }
    String line = before.ab.get(before.ab.size() - 1);
    ContentEntry common = new ContentEntry();
    common.ab = before.ab.subList(0, before.ab.size() - 1);
    ContentEntry both = new ContentEntry();
    both.a = prepend(line, tail.a);
    both.b = prepend(line, tail.b);
    List<ContentEntry> result = new ArrayList<>(content.subList(0, size - 2));
    result.add(common);
    result.add(both);
    return result;
  }

  private static List<String> prepend(String line, List<String> lines) {
    List<String> result = new ArrayList<>();
    result.add(line);
    if (lines != null) {
      result.addAll(lines);
    }
    return result;
  }

  /** The lines without the phantom line that stands for a final newline. */
  private static List<String> real(List<String> lines, boolean lastEntry) {
    boolean phantom = lastEntry && !lines.isEmpty() && lines.get(lines.size() - 1).isEmpty();
    return phantom ? lines.subList(0, lines.size() - 1) : lines;
  }

  /** Whether these lines end a file that lacks a final newline. */
  private static boolean unterminated(List<String> lines, boolean lastEntry) {
    return lastEntry && !lines.isEmpty() && !lines.get(lines.size() - 1).isEmpty();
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

    void add(char kind, List<String> text, boolean noFinalNewline) {
      for (String line : text) {
        lines.append(kind).append(line).append('\n');
      }
      if (noFinalNewline) {
        lines.append(NO_NEWLINE);
      }
      countA += kind == '+' ? 0 : text.size();
      countB += kind == '-' ? 0 : text.size();
      changed |= kind != ' ' && !text.isEmpty();
    }
  }

  private UnifiedDiff() {}
}
