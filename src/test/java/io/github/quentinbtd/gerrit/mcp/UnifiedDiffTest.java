package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;

import com.google.gerrit.extensions.common.DiffInfo;
import com.google.gerrit.extensions.common.DiffInfo.ContentEntry;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class UnifiedDiffTest {
  @Test
  public void rendersHeaderAndHunksWithThreeLinesOfContext() {
    DiffInfo diff = new DiffInfo();
    diff.diffHeader = List.of("diff --git a/f b/f", "--- a/f", "+++ b/f");
    diff.content =
        List.of(
            common(lines(1, 10)), // 1..10 on both sides
            change(List.of("old11"), List.of("new11", "new11b")),
            common(lines(12, 16)), // a 12..16, b 13..17: short gap, same hunk
            change(List.of("old17"), null),
            common(lines(18, 30)), // long gap: the hunk ends after three lines
            change(null, List.of("added")),
            common(List.of("l31", "l32", ""))); // the file ends with a newline
    assertThat(UnifiedDiff.render(diff))
        .isEqualTo(
            String.join(
                "\n",
                "diff --git a/f b/f",
                "--- a/f",
                "+++ b/f",
                "@@ -8,13 +8,13 @@",
                " l8",
                " l9",
                " l10",
                "-old11",
                "+new11",
                "+new11b",
                " l12",
                " l13",
                " l14",
                " l15",
                " l16",
                "-old17",
                " l18",
                " l19",
                " l20",
                "@@ -28,5 +28,6 @@",
                " l28",
                " l29",
                " l30",
                "+added",
                " l31",
                " l32",
                ""));
  }

  @Test
  public void skippedLinesAdvanceBothSides() {
    DiffInfo diff = new DiffInfo();
    ContentEntry skip = new ContentEntry();
    skip.skip = 40;
    diff.content = List.of(skip, common(lines(41, 42)), change(List.of("x", ""), List.of("y", "")));
    assertThat(UnifiedDiff.render(diff)).isEqualTo("@@ -41,3 +41,3 @@\n l41\n l42\n-x\n+y\n");
  }

  @Test
  public void addedAndDeletedFilesUseZeroRanges() {
    DiffInfo added = new DiffInfo();
    added.content = List.of(change(null, List.of("one", "two", "")));
    assertThat(UnifiedDiff.render(added)).isEqualTo("@@ -0,0 +1,2 @@\n+one\n+two\n");
    DiffInfo deleted = new DiffInfo();
    deleted.content = List.of(change(List.of("one", ""), null));
    assertThat(UnifiedDiff.render(deleted)).isEqualTo("@@ -1,1 +0,0 @@\n-one\n");
  }

  @Test
  public void finalNewlineIsNotRenderedAsAnEmptyLine() {
    // Gerrit splits content on newlines, so a file ending with one has a last empty line.
    DiffInfo added = new DiffInfo();
    added.content = List.of(change(null, List.of("one", "")));
    assertThat(UnifiedDiff.render(added)).isEqualTo("@@ -0,0 +1,1 @@\n+one\n");
    DiffInfo modified = new DiffInfo();
    modified.content =
        List.of(change(List.of("old"), List.of("new")), common(List.of("", "end", "")));
    assertThat(UnifiedDiff.render(modified)).isEqualTo("@@ -1,3 +1,3 @@\n-old\n+new\n \n end\n");
  }

  @Test
  public void missingFinalNewlineIsMarked() {
    // "hello" becomes "hello\n": Gerrit reports the line as common and adds an empty line.
    DiffInfo added = new DiffInfo();
    added.content = List.of(common(List.of("hello")), change(null, List.of("")));
    assertThat(UnifiedDiff.render(added))
        .isEqualTo("@@ -1,1 +1,1 @@\n-hello\n\\ No newline at end of file\n+hello\n");
    // The reverse.
    DiffInfo removed = new DiffInfo();
    removed.content = List.of(common(List.of("one", "hello")), change(List.of(""), null));
    assertThat(UnifiedDiff.render(removed))
        .isEqualTo("@@ -1,2 +1,2 @@\n one\n-hello\n+hello\n\\ No newline at end of file\n");
    // Neither side ends with a newline and the last line is unchanged.
    DiffInfo both = new DiffInfo();
    both.content = List.of(change(List.of("one"), List.of("ONE")), common(List.of("two")));
    assertThat(UnifiedDiff.render(both))
        .isEqualTo("@@ -1,2 +1,2 @@\n-one\n+ONE\n two\n\\ No newline at end of file\n");
  }

  @Test
  public void appendedEmptyLineIsARealLine() {
    // "x\n" becomes "x\n\ny\n": the common empty line is the old file's end, not a line.
    DiffInfo diff = new DiffInfo();
    diff.content = List.of(common(List.of("x", "")), change(null, List.of("y", "")));
    assertThat(UnifiedDiff.render(diff)).isEqualTo("@@ -1,1 +1,3 @@\n x\n+\n+y\n");
  }

  @Test
  public void binaryAndUnchangedFilesHaveNoHunks() {
    DiffInfo binary = new DiffInfo();
    // Gerrit's header already says so.
    binary.diffHeader = List.of("diff --git a/i.png b/i.png", "Binary files differ");
    binary.binary = true;
    assertThat(UnifiedDiff.render(binary))
        .isEqualTo("diff --git a/i.png b/i.png\nBinary files differ\n");
    DiffInfo unchanged = new DiffInfo();
    unchanged.content = List.of(common(lines(1, 20)));
    assertThat(UnifiedDiff.render(unchanged)).isEmpty();
  }

  private static List<String> lines(int from, int to) {
    List<String> lines = new ArrayList<>();
    for (int i = from; i <= to; i++) {
      lines.add("l" + i);
    }
    return lines;
  }

  private static ContentEntry common(List<String> lines) {
    ContentEntry entry = new ContentEntry();
    entry.ab = lines;
    return entry;
  }

  private static ContentEntry change(List<String> a, List<String> b) {
    ContentEntry entry = new ContentEntry();
    entry.a = a;
    entry.b = b;
    return entry;
  }
}
