package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static java.nio.charset.StandardCharsets.UTF_8;

import org.junit.Test;

public class TruncationTest {
  @Test
  public void keepsTextWithinTheLimit() {
    assertThat(Truncation.truncate("héllo", 6)).isEqualTo("héllo");
  }

  @Test
  public void cutsAndSaysHowMuchWasDropped() {
    assertThat(Truncation.truncate("abcdefghij", 4))
        .isEqualTo("abcd\n[truncated: 6 of 10 bytes omitted, limit is 4 bytes]");
  }

  @Test
  public void countsBytesTheToolDidNotEvenRead() {
    assertThat(Truncation.truncate(new Truncation.Cut("abcdef", 1000), 4))
        .isEqualTo("abcd\n[truncated: 996 of 1000 bytes omitted, limit is 4 bytes]");
    assertThat(Truncation.truncate(new Truncation.Cut("abcdef", -1), 4))
        .isEqualTo("abcd\n[truncated: the output continues, limit is 4 bytes]");
  }

  @Test
  public void neverSplitsAMultiByteCharacter() {
    // "é" is two bytes and "😀" four: a limit inside either drops the whole character.
    assertThat(Truncation.truncate("aé😀", 2)).startsWith("a\n[truncated: 6 of 7 bytes");
    String cut = Truncation.truncate("aé😀", 5);
    assertThat(cut).startsWith("aé\n[truncated: 4 of 7 bytes");
    assertThat(new String(cut.getBytes(UTF_8), UTF_8)).isEqualTo(cut);
  }
}
