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
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;

final class GetFileContent implements Tool {
  /** Git itself calls a file binary when a NUL byte appears in this many leading bytes. */
  private static final int BINARY_PROBE_BYTES = 8000;

  private final GerritApi gApi;

  @Inject
  GetFileContent(GerritApi gApi) {
    this.gApi = gApi;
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
        .string(
            "file_path",
            "Path of the file from the root of the repository, without a leading slash"
                + " (\"src/main/App.java\").")
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id", "file_path")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String path = args.get("file_path").getAsString();
    // Keep input that cannot name a file away from Gerrit's path handling.
    if (path.startsWith("/") || path.endsWith("/") || path.length() > 4096) {
      throw new BadRequestException(
          "file_path must be a file path relative to the repository root, like"
              + " \"src/main/App.java\"");
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (BinaryResult content = Lookup.revision(gApi, args).file(path).content()) {
      content.writeTo(bytes);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    byte[] file = bytes.toByteArray();
    for (int i = 0; i < Math.min(file.length, BINARY_PROBE_BYTES); i++) {
      if (file[i] == 0) {
        throw new BadRequestException(
            path + " is a binary file (" + file.length + " bytes); only text files can be read");
      }
    }
    return decode(file);
  }

  /**
   * Decodes as UTF-8; other encodings are still returned, but flagged instead of altered silently.
   */
  static String decode(byte[] file) {
    try {
      return UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
    } catch (CharacterCodingException e) {
      return "[note: this file is not valid UTF-8; undecodable bytes are shown as \uFFFD]\n"
          + new String(file, UTF_8);
    }
  }
}
