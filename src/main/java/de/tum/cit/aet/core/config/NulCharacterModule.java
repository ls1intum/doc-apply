package de.tum.cit.aet.core.config;

import org.springframework.boot.jackson.JacksonComponent;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.jdk.StringDeserializer;

/**
 * Rejects the character U+0000 in every text of a JSON request, because the database cannot store it.
 */
@JacksonComponent
public class NulCharacterModule {

    public static class RejectingDeserializer extends StringDeserializer {

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            String value = super.deserialize(parser, context);
            if (value != null && value.indexOf('\0') >= 0) {
                context.reportInputMismatch(this, "Text must not contain the character U+0000");
            }
            return value;
        }
    }
}
