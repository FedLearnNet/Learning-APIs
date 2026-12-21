package bio.cosy.feddb.local.api.workflow.node;

import bio.cosy.feddb.core.helper.JacksonHelper;
import bio.cosy.feddb.local.helper.QuarkusMappingConfig;
import org.mapstruct.Mapper;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;

@Mapper(config = QuarkusMappingConfig.class)
public interface HyperParamMapper {

    ObjectMapper objectMapper = JacksonHelper.newJsonMapper();


    default LinkedHashMap<String, Object> jsonStringToHyperparamsAllowError(String jsonString) {
        if (jsonString == null || jsonString.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(jsonString, objectMapper.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        } catch (JacksonException e) {
            return new LinkedHashMap<>();
        }
    }

    default LinkedHashMap<String, String> jsonStringToInputPathsAllowError(String jsonString) {
        if (jsonString == null || jsonString.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(jsonString, objectMapper.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, String.class));
        } catch (JacksonException e) {
            return new LinkedHashMap<>();
        }
    }

    default LinkedHashMap<String, Object> jsonStringToHyperparams(String jsonString) {
        if (jsonString == null || jsonString.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(jsonString, objectMapper.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        } catch (JacksonException e) {
            throw new RuntimeException("Error parsing JSON string to LinkedHashMap", e);
        }
    }

    default String hyperparamsToJsonString(LinkedHashMap<String, Object> hyperparams) {
        if (hyperparams == null || hyperparams.isEmpty()) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(hyperparams);
        } catch (JacksonException e) {
            throw new RuntimeException("Error converting LinkedHashMap to JSON string", e);
        }
    }

    default String hyperparamsToJsonStringAllowError(LinkedHashMap<String, Object> hyperparams) {
        if (hyperparams == null || hyperparams.isEmpty()) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(hyperparams);
        } catch (JacksonException e) {
            return "";
        }
    }

    default String inputPathsToJsonStringAllowError(LinkedHashMap<String, String> hyperparams) {
        if (hyperparams == null || hyperparams.isEmpty()) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(hyperparams);
        } catch (JacksonException e) {
            return "";
        }
    }
}
