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
                + "\"query\":{\"type\":\"string\",\"description\":\"A query.\"},"
                + "\"limit\":{\"type\":\"integer\",\"description\":\"A limit.\",\"minimum\":1}},"
                + "\"required\":[\"query\"],\"additionalProperties\":false}");
  }

  @Test
  public void validatesListsOfStrings() throws Exception {
    JsonObject schema = new Schema().strings("add", "Tags.").build();
    assertThat(schema.getAsJsonObject("properties").get("add").toString())
        .isEqualTo(
            "{\"type\":\"array\",\"description\":\"Tags.\",\"items\":{\"type\":\"string\"}}");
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
  public void labelsAreTrimmedAsGerritDoes() throws Exception {
    assertThat(Schema.label("topic", " my topic\n")).isEqualTo("my topic");
    // Gerrit keeps a no-break space around a topic but strips it from a hashtag: refused.
    assertThrows(BadRequestException.class, () -> Schema.label("topic", "\u00a0"));
    assertThrows(BadRequestException.class, () -> Schema.label("topic", "release\u00a0"));
    assertThrows(BadRequestException.class, () -> Schema.label("topic", " \u00a0release"));
    assertThrows(BadRequestException.class, () -> Schema.label("topic", "a\nb"));
    assertThat(Schema.label("topic", "a".repeat(200))).hasLength(200);
    assertThrows(BadRequestException.class, () -> Schema.label("topic", "a".repeat(201)));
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
