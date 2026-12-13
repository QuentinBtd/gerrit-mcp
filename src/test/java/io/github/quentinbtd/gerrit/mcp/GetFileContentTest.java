package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;

import org.junit.Test;

public class GetFileContentTest {
  @Test
  public void utf8IsReturnedAsIs() {
    assertThat(GetFileContent.decode("café\n".getBytes(UTF_8))).isEqualTo("café\n");
    assertThat(GetFileContent.decode(new byte[0])).isEmpty();
  }

  @Test
  public void otherEncodingsAreFlaggedInsteadOfSilentlyAltered() {
    assertThat(GetFileContent.decode("café\n".getBytes(ISO_8859_1)))
        .isEqualTo(
            "[note: this file is not valid UTF-8; undecodable bytes are shown as �]\n" + "caf�\n");
  }
}
