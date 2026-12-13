package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.common.base.CharMatcher;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;

/** Builds the JSON Schema of a tool's arguments and validates arguments against it. */
final class Schema {
  private static final int MAX_LABEL_LENGTH = 200;

  private final JsonObject properties = new JsonObject();
  private final JsonArray required = new JsonArray();

  /** A string that is not empty: no tool has a use for an empty one. */
  Schema string(String name, String description) {
    property(name, "string", description);
    properties.getAsJsonObject(name).addProperty("minLength", 1);
    return this;
  }

  /** A list of strings. */
  Schema strings(String name, String description) {
    property(name, "array", description);
    JsonObject items = new JsonObject();
    items.addProperty("type", "string");
    items.addProperty("minLength", 1);
    properties.getAsJsonObject(name).add("items", items);
    return this;
  }

  Schema integer(String name, String description, int minimum) {
    property(name, "integer", description);
    properties.getAsJsonObject(name).addProperty("minimum", minimum);
    return this;
  }

  Schema required(String... names) {
    for (String name : names) {
      required.add(name);
    }
    return this;
  }

  JsonObject build() {
    JsonObject schema = new JsonObject();
    schema.addProperty("type", "object");
    schema.add("properties", properties);
    schema.add("required", required);
    schema.addProperty("additionalProperties", false);
    return schema;
  }

  private Schema property(String name, String type, String description) {
    JsonObject property = new JsonObject();
    property.addProperty("type", type);
    property.addProperty("description", description);
    properties.add(name, property);
    return this;
  }

  /** Covers exactly what the builder above can express. */
  static void validate(JsonObject schema, JsonObject args) throws BadRequestException {
    JsonObject properties = schema.getAsJsonObject("properties");
    for (JsonElement name : schema.getAsJsonArray("required")) {
      if (!args.has(name.getAsString())) {
        throw new BadRequestException("Missing required argument: " + name.getAsString());
      }
    }
    for (Map.Entry<String, JsonElement> arg : args.entrySet()) {
      String name = arg.getKey();
      JsonElement value = arg.getValue();
      JsonObject property = properties.getAsJsonObject(name);
      if (property == null) {
        throw new BadRequestException(
            "Unknown argument: "
                + name
                + " (allowed: "
                + String.join(", ", properties.keySet())
                + ")");
      }
      String type = property.get("type").getAsString();
      if (type.equals("string")) {
        if (!JsonRpc.isString(value)) {
          throw new BadRequestException("Argument " + name + " must be a string");
        }
        if (value.getAsString().isBlank()) {
          throw new BadRequestException("Argument " + name + " must not be empty");
        }
        if (!wellFormed(value)) {
          throw new BadRequestException("Argument " + name + " must be well-formed Unicode text");
        }
      } else if (type.equals("array")) {
        boolean valid = value.isJsonArray();
        for (int i = 0; valid && i < value.getAsJsonArray().size(); i++) {
          JsonElement item = value.getAsJsonArray().get(i);
          valid = JsonRpc.isString(item) && !item.getAsString().isBlank() && wellFormed(item);
        }
        if (!valid) {
          throw new BadRequestException(
              "Argument " + name + " must be a list of non-empty strings of well-formed Unicode");
        }
      } else {
        int number;
        try {
          if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new ArithmeticException();
          }
          number = value.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
          throw new BadRequestException("Argument " + name + " must be an integer");
        }
        int minimum = property.get("minimum").getAsInt();
        if (number < minimum) {
          throw new BadRequestException("Argument " + name + " must be at least " + minimum);
        }
      }
    }
  }

  /** An unpaired surrogate cannot be stored: Gerrit would silently write "?" instead. */
  private static boolean wellFormed(JsonElement string) {
    return UTF_8.newEncoder().canEncode(string.getAsString());
  }

  /**
   * Checks a short label (a topic, a hashtag) and returns it. Gerrit trims surrounding whitespace
   * and control characters, by rules that differ between topics and hashtags, and stores other
   * control characters as spaces. Nothing is fixed here: a value Gerrit would alter is refused, so
   * that a tool never acts on another label than the one it was given and reports.
   */
  static String label(String name, String label) throws BadRequestException {
    if (label.chars().anyMatch(Character::isISOControl)) {
      throw new BadRequestException("Argument " + name + " must not contain control characters");
    }
    if (label.isEmpty() || !CharMatcher.whitespace().trimFrom(label).equals(label)) {
      throw new BadRequestException("Argument " + name + " must not start or end with a space");
    }
    // Gerrit sets no limit, but its index cannot hold a term above 32766 bytes and a change
    // that cannot be indexed is broken. Longer existing labels are left to the REST API.
    if (label.length() > MAX_LABEL_LENGTH) {
      throw new BadRequestException(
          "Argument " + name + " must not be longer than " + MAX_LABEL_LENGTH + " characters");
    }
    return label;
  }
}
