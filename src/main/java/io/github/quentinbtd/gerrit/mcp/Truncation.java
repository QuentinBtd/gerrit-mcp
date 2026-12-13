package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

final class Truncation {
  /** Cuts {@code text} to at most {@code maxBytes} UTF-8 bytes and says so in a trailing line. */
  static String truncate(String text, int maxBytes) {
    byte[] bytes = text.getBytes(UTF_8);
    if (bytes.length <= maxBytes) {
      return text;
    }
    int cut = maxBytes;
    // Step back out of a multi-byte character (continuation bytes are 10xxxxxx).
    while (cut > 0 && (bytes[cut] & 0xC0) == 0x80) {
      cut--;
    }
    return new String(bytes, 0, cut, UTF_8)
        + String.format(
            "\n[truncated: %d of %d bytes omitted, limit is %d bytes]",
            bytes.length - cut, bytes.length, maxBytes);
  }

  private Truncation() {}
}
