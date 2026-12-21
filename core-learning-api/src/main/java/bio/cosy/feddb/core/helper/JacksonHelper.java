package bio.cosy.feddb.core.helper;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.databind.json.JsonMapper;

public final class JacksonHelper {

    public static JsonMapper newJsonMapper() {
        return withEnumNames(JsonMapper.builder()).build();
    }

    public static <M extends ObjectMapper, B extends MapperBuilder<M, B>> B withEnumNames(B builder) {
        return builder.disable(EnumFeature.READ_ENUMS_USING_TO_STRING, EnumFeature.WRITE_ENUMS_USING_TO_STRING);
    }
}
