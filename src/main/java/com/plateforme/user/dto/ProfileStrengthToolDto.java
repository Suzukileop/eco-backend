package com.plateforme.user.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

import java.io.IOException;

/**
 * Skill / tool mastered by a creator.
 * Legacy JSONB values were plain strings — {@link Deserializer} still accepts those.
 */
@JsonDeserialize(using = ProfileStrengthToolDto.Deserializer.class)
public record ProfileStrengthToolDto(
        String name,
        String description
) {
    public static final class Deserializer extends JsonDeserializer<ProfileStrengthToolDto> {
        @Override
        public ProfileStrengthToolDto deserialize(JsonParser parser, DeserializationContext context)
                throws IOException {
            JsonNode node = parser.getCodec().readTree(parser);
            if (node == null || node.isNull()) {
                return null;
            }
            if (node.isTextual()) {
                String text = node.asText();
                return text == null || text.isBlank() ? null : new ProfileStrengthToolDto(text.trim(), null);
            }
            if (!node.isObject()) {
                return null;
            }
            String name = firstNonBlank(
                    textOrNull(node.get("name")),
                    textOrNull(node.get("value"))
            );
            if (name == null) {
                return null;
            }
            String description = textOrNull(node.get("description"));
            return new ProfileStrengthToolDto(name, description);
        }

        private static String textOrNull(JsonNode node) {
            if (node == null || node.isNull() || !node.isTextual()) {
                return null;
            }
            String value = node.asText();
            return value == null || value.isBlank() ? null : value.trim();
        }

        private static String firstNonBlank(String a, String b) {
            if (a != null && !a.isBlank()) {
                return a.trim();
            }
            if (b != null && !b.isBlank()) {
                return b.trim();
            }
            return null;
        }
    }
}
