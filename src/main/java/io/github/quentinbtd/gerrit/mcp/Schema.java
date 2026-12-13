package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;

/** Builds the JSON Schema of a tool's arguments and validates arguments against it. */
final class Schema {
  private final JsonObject properties = new JsonObject();
  private final JsonArray required = new JsonArray();

  Schema string(String name, String description) {
    return property(name, "string", description);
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
      if (property.get("type").getAsString().equals("string")) {
        if (!JsonRpc.isString(value)) {
          throw new BadRequestException("Argument " + name + " must be a string");
        }
        if (value.getAsString().isBlank()) {
          throw new BadRequestException("Argument " + name + " must not be empty");
        }
        // An unpaired surrogate cannot be stored: Gerrit would silently write "?" instead.
        if (!UTF_8.newEncoder().canEncode(value.getAsString())) {
          throw new BadRequestException("Argument " + name + " must be well-formed Unicode text");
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
}
