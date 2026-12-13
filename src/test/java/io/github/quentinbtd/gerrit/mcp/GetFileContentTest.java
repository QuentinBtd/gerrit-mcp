package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static com.google.gerrit.testing.GerritJUnit.assertThrows;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.BinaryResult;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import org.junit.Test;

public class GetFileContentTest {
  @Test
  public void utf8IsReturnedAsIs() {
    assertThat(GetFileContent.decode("café\n".getBytes(UTF_8))).isEqualTo("café\n");
    assertThat(GetFileContent.decode(new byte[0])).isEmpty();
  }

  @Test
  public void smallFileIsReadWhole() throws Exception {
    assertThat(GetFileContent.read(BinaryResult.create("héllo\n"), 100, "f")).isEqualTo("héllo\n");
  }

  @Test
  public void readingStopsAtTheLimit() throws Exception {
    Object read = GetFileContent.read(endless((byte) 'x', 1_000_000), 10, "f");
    Truncation.Cut cut = (Truncation.Cut) read;
    assertThat(cut.text()).startsWith("xxxxxxxxxx");
    assertThat(cut.text().length()).isAtMost(20);
    assertThat(cut.totalBytes()).isEqualTo(1_000_000);
  }

  @Test
  public void cutInsideAMultiByteCharacterIsNotMistakenForAnotherEncoding() throws Exception {
    Truncation.Cut cut =
        (Truncation.Cut) GetFileContent.read(BinaryResult.create("é".repeat(100)), 9, "f");
    assertThat(cut.text()).doesNotContain("note");
    assertThat(cut.text()).matches("é+");
  }

  @Test
  public void binaryFileIsRefusedWithoutReadingItAll() {
    BadRequestException e =
        assertThrows(
            BadRequestException.class,
            () -> GetFileContent.read(endless((byte) 0, 1_000_000), 100_000, "image.bin"));
    assertThat(e).hasMessageThat().contains("image.bin is a binary file");
  }

  /** A stream of {@code size} identical bytes that fails the test if read far past the start. */
  private static BinaryResult endless(byte value, long size) {
    return new BinaryResult() {
      @Override
      public void writeTo(OutputStream out) throws IOException {
        byte[] chunk = new byte[1024];
        Arrays.fill(chunk, value);
        for (int written = 0; written < size; written += chunk.length) {
          if (written > 200_000) {
            throw new AssertionError("read " + written + " bytes of a stream that had to stop");
          }
          out.write(chunk);
        }
      }
    }.setContentLength(size);
  }

  @Test
  public void otherEncodingsAreFlaggedInsteadOfSilentlyAltered() {
    assertThat(GetFileContent.decode("café\n".getBytes(ISO_8859_1)))
        .isEqualTo(
            "[note: this file is not valid UTF-8; undecodable bytes are shown as �]\n" + "caf�\n");
  }
}
