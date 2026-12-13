package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static com.google.gerrit.testing.GerritJUnit.assertThrows;

import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;

public class SchemaTest {
  private static final JsonObject SCHEMA =
      new Schema()
          .string("query", "A query.")
          .integer("limit", "A limit.", 1)
          .required("query")
          .build();

  @Test
  public void buildsAClosedObjectSchema() {
    assertThat(SCHEMA.toString())
        .isEqualTo(
            "{\"type\":\"object\",\"properties\":{"
                + "\"query\":{\"type\":\"string\",\"description\":\"A query.\",\"minLength\":1},"
                + "\"limit\":{\"type\":\"integer\",\"description\":\"A limit.\",\"minimum\":1}},"
                + "\"required\":[\"query\"],\"additionalProperties\":false}");
  }

  @Test
  public void validatesListsOfStrings() throws Exception {
    JsonObject schema = new Schema().strings("add", "Tags.").build();
    assertThat(schema.getAsJsonObject("properties").get("add").toString())
        .isEqualTo(
            "{\"type\":\"array\",\"description\":\"Tags.\",\"items\":{\"type\":\"string\",\"minLength\":1}}");
    Schema.validate(schema, args("{\"add\":[\"a\",\"b\"]}"));
    Schema.validate(schema, args("{\"add\":[]}"));
    for (String invalid : new String[] {"\"a\"", "[1]", "[\"\"]", "[[\"a\"]]", "[null]"}) {
      BadRequestException e =
          assertThrows(
              BadRequestException.class,
              () -> Schema.validate(schema, args("{\"add\":" + invalid + "}")));
      assertThat(e).hasMessageThat().startsWith("Argument add must be a list of non-empty");
    }
  }

  @Test
  public void labelsAreOnlyAcceptedAsGerritWouldStoreThem() throws Exception {
    assertThat(Schema.label("topic", "my topic")).isEqualTo("my topic");
    // Gerrit trims, strips or rewrites these, differently for topics and hashtags.
    for (String altered :
        new String[] {" a", "a\n", "\u00a0a", "a\u00a0", "\u001ba", "a\nb", "a\u0000", " "}) {
      assertThrows(BadRequestException.class, () -> Schema.label("topic", altered));
    }
    assertThat(Schema.label("topic", "a".repeat(200))).hasLength(200);
    assertThrows(BadRequestException.class, () -> Schema.label("topic", "a".repeat(201)));
  }

  @Test
  public void validatesBooleansIntegerMapsAndListsOfObjects() throws Exception {
    JsonObject schema =
        new Schema()
            .bool("flag", "A flag.")
            .integers("labels", "Votes.")
            .objects(
                "comments",
                "Comments.",
                new Schema()
                    .string("path", "A path.")
                    .integer("line", "A line.", 1)
                    .required("path"))
            .build();
    JsonObject properties = schema.getAsJsonObject("properties");
    assertThat(properties.get("flag").toString())
        .isEqualTo("{\"type\":\"boolean\",\"description\":\"A flag.\"}");
    assertThat(properties.get("labels").toString())
        .isEqualTo(
            "{\"type\":\"object\",\"description\":\"Votes.\","
                + "\"additionalProperties\":{\"type\":\"integer\"}}");
    assertThat(properties.getAsJsonObject("comments").getAsJsonObject("items").toString())
        .isEqualTo(
            new Schema()
                .string("path", "A path.")
                .integer("line", "A line.", 1)
                .required("path")
                .build()
                .toString());

    Schema.validate(
        schema,
        args(
            "{\"flag\":true,\"labels\":{\"Code-Review\":-1},"
                + "\"comments\":[{\"path\":\"a\",\"line\":3},{\"path\":\"b\"}]}"));
    String[][] invalid = {
      {"{\"flag\":\"true\"}", "Argument flag must be true or false"},
      {"{\"labels\":[1]}", "Argument labels must be an object with integer values"},
      {
        "{\"labels\":{\"Code-Review\":\"+1\"}}",
        "Argument labels must be an object with integer values"
      },
      {
        "{\"labels\":{\"Code-Review\":1.5}}",
        "Argument labels must be an object with integer values"
      },
      {"{\"comments\":{}}", "Argument comments must be a list of objects"},
      {"{\"comments\":[\"a\"]}", "Argument comments must be a list of objects"},
      {"{\"comments\":[{\"line\":3}]}", "In comments: Missing required argument: path"},
      {
        "{\"comments\":[{\"path\":\"a\",\"line\":0}]}",
        "In comments: Argument line must be at least 1"
      },
      {
        "{\"comments\":[{\"path\":\"a\",\"x\":0}]}",
        "In comments: Unknown argument: x (allowed: path, line)"
      },
    };
    for (String[] c : invalid) {
      BadRequestException e =
          assertThrows(BadRequestException.class, () -> Schema.validate(schema, args(c[0])));
      assertThat(e).hasMessageThat().isEqualTo(c[1]);
    }
  }

  @Test
  public void acceptsValidArguments() throws Exception {
    Schema.validate(SCHEMA, args("{\"query\":\"is:open\",\"limit\":5}"));
    Schema.validate(SCHEMA, args("{\"query\":\"is:open\"}"));
  }

  @Test
  public void rejectsInvalidArguments() {
    assertThat(messageOf("{}")).isEqualTo("Missing required argument: query");
    assertThat(messageOf("{\"query\":\"\"}")).isEqualTo("Argument query must not be empty");
    assertThat(messageOf("{\"query\":5}")).isEqualTo("Argument query must be a string");
    // Gerrit trims control characters too and drops a comment that is then empty.
    assertThat(messageOf("{\"query\":\"\\u0000\"}")).isEqualTo("Argument query must not be empty");
    // An unpaired surrogate cannot be stored: Gerrit would silently write "?" instead.
    assertThat(messageOf("{\"query\":\"a\\uD800\"}"))
        .isEqualTo("Argument query must be well-formed Unicode text");
    assertThat(messageOf("{\"query\":null}")).isEqualTo("Argument query must be a string");
    assertThat(messageOf("{\"query\":\"a\",\"limit\":\"5\"}"))
        .isEqualTo("Argument limit must be an integer");
    assertThat(messageOf("{\"query\":\"a\",\"limit\":1.5}"))
        .isEqualTo("Argument limit must be an integer");
    assertThat(messageOf("{\"query\":\"a\",\"limit\":0}"))
        .isEqualTo("Argument limit must be at least 1");
    assertThat(messageOf("{\"query\":\"a\",\"limit\":99999999999}"))
        .isEqualTo("Argument limit must be an integer");
    assertThat(messageOf("{\"query\":\"a\",\"other\":1}"))
        .isEqualTo("Unknown argument: other (allowed: query, limit)");
  }

  private static JsonObject args(String json) {
    return JsonParser.parseString(json).getAsJsonObject();
  }

  private static String messageOf(String json) {
    return assertThrows(BadRequestException.class, () -> Schema.validate(SCHEMA, args(json)))
        .getMessage();
  }
}
