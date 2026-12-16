package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.api.projects.TagApi;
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
    return "Creates a tag in a project: an annotated tag with the caller as tagger when "
        + "\"message\" is given, a lightweight tag otherwise. Needs the right to create tags "
        + "there. Fails when the tag exists. Returns the name of the created tag; see "
        + "list_tags for what it points to.";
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
            "What the tag points to, which the caller must be able to see: a full commit SHA-1, or"
                + " the name of a branch or of a tag (a short name is a branch before a tag;"
                + " \"refs/heads/...\" and \"refs/tags/...\" say which). Default: the HEAD of the "
                + "project.")
        .string("message", "Message of the tag; makes it an annotated tag.")
        .required("project", "tag")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ProjectApi project = Lookup.project(gApi, args);
    Lookup.refName("tag", args);
    TagInput input = new TagInput();
    input.revision = Lookup.commit(project, args);
    if (args.has("message")) {
      input.message = args.get("message").getAsString();
    }
    String tag = args.get("tag").getAsString();
    // Not read back: the caller may create a tag they cannot read.
    TagApi unused = project.tag(tag).create(input);
    JsonObject result = new JsonObject();
    result.addProperty("created", tag);
    return result;
  }
}
