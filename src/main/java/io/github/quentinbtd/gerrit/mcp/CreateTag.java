package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.TagInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class CreateTag implements Tool {
  private final GerritApi gApi;

  @Inject
  CreateTag(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "create_tag";
  }

  @Override
  public String description() {
    return "Creates a tag in a project: an annotated tag signed off by the caller when "
        + "\"message\" is given, a lightweight tag otherwise. Needs the right to create tags "
        + "there. Fails when the tag exists. Returns the tag as a TagInfo JSON entity.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .string("tag", "Name of the new tag (\"v1.0\").")
        .string(
            "revision",
            "What the tag points to: a commit SHA-1, a branch or a tag. Default: the HEAD of "
                + "the project.")
        .string("message", "Message of the tag; makes it an annotated tag.")
        .required("project", "tag")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    TagInput input = new TagInput();
    if (args.has("revision")) {
      input.revision = args.get("revision").getAsString();
    }
    if (args.has("message")) {
      input.message = args.get("message").getAsString();
    }
    return Lookup.project(gApi, args).tag(args.get("tag").getAsString()).create(input).get();
  }
}
