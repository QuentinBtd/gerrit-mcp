package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;

import org.junit.Test;

public class GetBugsFromClTest {
  @Test
  public void readsFootersOfAMessageWithWindowsLineEnds() {
    assertThat(GetBugsFromCl.bugs("Fix\r\n\r\nBug: 1\r\nbody\r\n\r\nBug: 42\r\nChange-Id: I1\r\n"))
        .containsExactly("42");
  }

  @Test
  public void theSubjectIsNotAFooter() {
    assertThat(GetBugsFromCl.bugs("Bug: prevent duplicates\nmore: of it\n")).isEmpty();
  }
}
