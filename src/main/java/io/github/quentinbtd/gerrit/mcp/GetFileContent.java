package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.BinaryResult;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.util.Arrays;

final class GetFileContent implements Tool {
  /** Git itself calls a file binary when a NUL byte appears in this many leading bytes. */
  static final int BINARY_PROBE_BYTES = 8000;

  static final String PATH_DESCRIPTION =
      "Path of the file from the root of the repository, without a leading slash"
          + " (\"src/main/App.java\").";

  private static final String NOT_UTF_8 =
      "[note: this file is not valid UTF-8; undecodable bytes are shown as \uFFFD]\n";

  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetFileContent(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_file_content";
  }

  @Override
  public String description() {
    return "Returns the full content of one file as it is in one revision (patch set) of a change,"
        + " as plain text. The file does not have to be modified by the change: any file of the"
        + " repository at that revision can be read, which gives the context around a diff."
        + " Binary files are refused. A file that is not valid UTF-8 starts with a \"[note:"
        + " ...]\" line. Long files are cut and end with a \"[truncated: ...]\" line.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("file_path", PATH_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id", "file_path")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String path = path(args);
    try (BinaryResult content = Lookup.revision(gApi, args).file(path).content()) {
      return read(content, config.maxDiffBytes, path);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The file_path argument, checked. */
  static String path(JsonObject args) throws BadRequestException {
    String path = args.get("file_path").getAsString();
    // Keep input that cannot name a file away from Gerrit's path handling.
    if (path.startsWith("/") || path.endsWith("/") || path.length() > 4096) {
      throw new BadRequestException(
          "file_path must be a file path relative to the repository root, like"
              + " \"src/main/App.java\"");
    }
    return path;
  }

  /**
   * Reads the content as text, as a String when it is complete or as a {@link Truncation.Cut}.
   * Stops reading as soon as the file proves binary or more than {@code maxBytes} were read: a
   * repository can hold files larger than the heap.
   */
  static Object read(BinaryResult content, int maxBytes, String path)
      throws BadRequestException, IOException {
    // A few bytes over the limit, so that the cut never needs the bytes that were not read.
    Prefix prefix = new Prefix(Math.min(maxBytes, Integer.MAX_VALUE - 4) + 4);
    try {
      content.writeTo(prefix);
    } catch (Stop stop) {
      if (stop.binary) {
        throw new BadRequestException(path + " is a binary file; only text files can be read");
      }
    }
    byte[] kept = prefix.kept.toByteArray();
    if (prefix.seen <= kept.length) {
      return decode(kept);
    }
    // Drop the last character, which may be incomplete and would look like another encoding.
    int end = kept.length;
    for (int i = 0; i < 3 && end > 0 && (kept[end - 1] & 0xC0) == 0x80; i++) {
      end--;
    }
    String text = decode(Arrays.copyOf(kept, Math.max(0, end - 1)));
    // Replacement characters change the size: the bytes left cannot be counted.
    return new Truncation.Cut(text, text.startsWith(NOT_UTF_8) ? -1 : content.getContentLength());
  }

  /** Thrown to stop Gerrit from streaming the rest of a file. */
  private static final class Stop extends IOException {
    private static final long serialVersionUID = 1L;
    final boolean binary;

    Stop(boolean binary) {
      this.binary = binary;
    }
  }

  /**
   * Keeps the first {@code limit} bytes written and stops the writer once it is past both the limit
   * and the binary probe.
   */
  private static final class Prefix extends OutputStream {
    final ByteArrayOutputStream kept = new ByteArrayOutputStream();
    private final int limit;
    long seen;

    Prefix(int limit) {
      this.limit = limit;
    }

    @Override
    public void write(int b) throws IOException {
      write(new byte[] {(byte) b}, 0, 1);
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
      for (int i = 0; i < length && seen + i < BINARY_PROBE_BYTES; i++) {
        if (bytes[offset + i] == 0) {
          throw new Stop(true);
        }
      }
      seen += length;
      kept.write(bytes, offset, Math.min(length, limit - kept.size()));
      if (seen > limit && seen >= BINARY_PROBE_BYTES) {
        throw new Stop(false);
      }
    }
  }

  /**
   * Decodes as UTF-8; other encodings are still returned, but flagged instead of altered silently.
   */
  static String decode(byte[] file) {
    try {
      return UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
    } catch (CharacterCodingException e) {
      return NOT_UTF_8 + new String(file, UTF_8);
    }
  }
}
