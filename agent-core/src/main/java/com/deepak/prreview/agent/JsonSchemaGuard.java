package com.deepak.prreview.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

public final class JsonSchemaGuard {

    public ValidationResult validate(JsonNode schema, JsonNode value) {
        if (!value.isObject()) {
            return ValidationResult.invalid("Arguments must be a JSON object");
        }
        JsonNode requiredFields = schema.path("required");
        for (JsonNode requiredField : requiredFields) {
            String fieldName = requiredField.asText();
            if (!value.has(fieldName)) {
                return ValidationResult.invalid("Missing required field: " + fieldName);
            }
        }
        JsonNode properties = schema.path("properties");
        for (Map.Entry<String, JsonNode> field : value.properties()) {
            JsonNode propertySchema = properties.get(field.getKey());
            if (propertySchema == null && !schema.path("additionalProperties").asBoolean(true)) {
                return ValidationResult.invalid("Unknown field: " + field.getKey());
            }
            if (propertySchema != null && !matchesType(propertySchema.path("type").asText(), field.getValue())) {
                return ValidationResult.invalid("Invalid type for field: " + field.getKey());
            }
        }
        return ValidationResult.success();
    }

    private boolean matchesType(String expectedType, JsonNode value) {
        return switch (expectedType) {
            case "string" -> value.isTextual();
            case "integer" -> value.isIntegralNumber();
            case "number" -> value.isNumber();
            case "boolean" -> value.isBoolean();
            case "array" -> value.isArray();
            case "object" -> value.isObject();
            case "" -> true;
            default -> false;
        };
    }

    public record ValidationResult(boolean valid, String error) {

        public static ValidationResult success() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult invalid(String error) {
            return new ValidationResult(false, error);
        }
    }
}
