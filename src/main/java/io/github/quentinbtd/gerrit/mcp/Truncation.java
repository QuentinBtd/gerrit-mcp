package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

final class Truncation {
  /**
   * The beginning of an output of {@code totalBytes} bytes (-1 when unknown) that a tool stopped
   * reading because the rest could never fit in the limit.
   */
  record Cut(String text, long totalBytes) {}

  /** Cuts {@code text} to at most {@code maxBytes} UTF-8 bytes and says so in a trailing line. */
  static String truncate(String text, int maxBytes) {
    byte[] bytes = text.getBytes(UTF_8);
    return bytes.length <= maxBytes ? text : cut(bytes, maxBytes, bytes.length);
  }

  static String truncate(Cut cut, int maxBytes) {
    return cut(cut.text().getBytes(UTF_8), maxBytes, cut.totalBytes());
  }

  private static String cut(byte[] bytes, int maxBytes, long totalBytes) {
    int cut = Math.min(maxBytes, bytes.length);
    // Step back out of a multi-byte character (continuation bytes are 10xxxxxx).
    while (cut > 0 && cut < bytes.length && (bytes[cut] & 0xC0) == 0x80) {
      cut--;
    }
    String kept = new String(bytes, 0, cut, UTF_8);
    return totalBytes < 0
        ? kept + String.format("\n[truncated: the output continues, limit is %d bytes]", maxBytes)
        : kept
            + String.format(
                "\n[truncated: %d of %d bytes omitted, limit is %d bytes]",
                totalBytes - cut, totalBytes, maxBytes);
  }

  private Truncation() {}
}
