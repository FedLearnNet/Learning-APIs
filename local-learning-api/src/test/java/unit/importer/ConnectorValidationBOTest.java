package unit.importer;

import bio.cosy.feddb.local.api.importer.validation.ConnectorValidationBO;
import bio.cosy.feddb.local.api.importer.validation.ConnectorValidationBulkRequestDTO;
import bio.cosy.feddb.local.api.importer.validation.ConnectorValidationResultDTO;
import bio.cosy.feddb.core.api.datamodler.datatype.DataTypeNodeDTO;
import bio.cosy.feddb.core.api.datamodler.datatype.DataTypes;
import bio.cosy.feddb.core.api.datamodler.validation.DataTypeValidationDTO;
import bio.cosy.feddb.core.api.datamodler.validation.DataTypeValidationType;
import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectorValidationBOTest {

    private final ConnectorValidationBO validationBO = new ConnectorValidationBO() {
        @Override
        public ConnectorValidationResultDTO validate(Object value, Long schemaId) {
            return new ConnectorValidationResultDTO(String.valueOf(value), schemaId, true);
        }

        @Override
        protected boolean isExternalIdMapping(String mapping) {
            return "Unique Patient ID".equals(mapping);
        }
    };

    @Test
    void externalIdMappingIsAlwaysValidWithoutSchemaId() {
        ConnectorValidationResultDTO result = validationBO.checkValidations(
                1L,
                "",
                null,
                "Unique Patient ID",
                "user"
        );

        assertEquals(true, result.isValid());
        assertEquals("Valid", result.getMessage());
    }

    @Test
    void bulkValidationSupportsSingleAndMultipleValuesInRequestOrder() {
        ConnectorValidationBulkRequestDTO single = new ConnectorValidationBulkRequestDTO();
        single.setSchemaId(10L);
        single.setValue("category-a");

        ConnectorValidationBulkRequestDTO multiple = new ConnectorValidationBulkRequestDTO();
        multiple.setSchemaId(20L);
        multiple.setValue(0);
        multiple.setValues(List.of(1, 25, 100));

        ConnectorValidationBulkRequestDTO externalId = new ConnectorValidationBulkRequestDTO();
        externalId.setMapping("Unique Patient ID");
        externalId.setValues(List.of("PAT-1", ""));

        List<ConnectorValidationResultDTO> results = validationBO.checkValidationsBulk(
                1L,
                List.of(single, multiple, externalId),
                "user"
        );

        assertEquals(List.of("category-a", "0", "1", "25", "100", "Valid", "Valid"),
                results.stream().map(ConnectorValidationResultDTO::getMessage).toList());
        assertEquals(7, results.size());
        assertEquals(List.of(10L, 20L, 20L, 20L, 20L),
                results.stream()
                        .map(ConnectorValidationResultDTO::getSchemaId)
                        .filter(java.util.Objects::nonNull)
                        .toList());
    }

    @Test
    void blankValueUsesTargetNullabilityEvenWithoutOtherValidationRules() {
        DataTypeNodeDTO nullable = dataType(false, true);
        DataTypeNodeDTO required = dataType(true, true);
        DataTypeNodeDTO nonNullable = dataType(false, false);

        assertTrue(validationBO.validate("", 10L, nullable).isValid());
        assertFalse(validationBO.validate("", 10L, required).isValid());
        assertFalse(validationBO.validate("", 10L, nonNullable).isValid());
    }

    static Stream<Arguments> kindCases() {
        return Stream.of(
                Arguments.of("categorical not in options", categorical("A", "B"), "C", ValidationErrorKind.NOT_ALLOWED_VALUE),
                Arguments.of("required empty", required(DataTypes.STRING), "", ValidationErrorKind.REQUIRED),
                Arguments.of("INT not a number", typed(DataTypes.INT), "abc", ValidationErrorKind.TYPE),
                Arguments.of("INT with decimals", typed(DataTypes.INT), "1.5", ValidationErrorKind.TYPE),
                Arguments.of("BOOLEAN yes", typed(DataTypes.BOOLEAN), "yes", ValidationErrorKind.TYPE),
                Arguments.of("FLOAT not a number", typed(DataTypes.FLOAT), "x", ValidationErrorKind.TYPE),
                Arguments.of("DATE unparseable", typed(DataTypes.DATE), "31.01.2024", ValidationErrorKind.DATE),
                Arguments.of("DATE with time", typed(DataTypes.DATE), "2024-01-01T10:00:00Z", ValidationErrorKind.DATE),
                Arguments.of("FLOAT below MIN", withRule(DataTypes.FLOAT, DataTypeValidationType.MIN, "5"), "3", ValidationErrorKind.MIN),
                Arguments.of("INT above MAX", withRule(DataTypes.INT, DataTypeValidationType.MAX, "10"), "11", ValidationErrorKind.MAX),
                Arguments.of("STRING too short", withRule(DataTypes.STRING, DataTypeValidationType.MINLENGTH, "3"), "ab", ValidationErrorKind.MINLENGTH),
                Arguments.of("STRING too long", withRule(DataTypes.STRING, DataTypeValidationType.MAXLENGTH, "2"), "abc", ValidationErrorKind.MAXLENGTH),
                Arguments.of("STRING pattern", withRule(DataTypes.STRING, DataTypeValidationType.PATTERN, "^[0-9]+$"), "a1", ValidationErrorKind.PATTERN));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kindCases")
    void validateSetsKindPerRule(String caseName, DataTypeNodeDTO node, String value, ValidationErrorKind expected) {
        ConnectorValidationResultDTO result = validationBO.validate(value, 10L, node);

        assertFalse(result.isValid());
        assertEquals(expected, result.getKind());
    }

    @Test
    void missingSchemaIdOrNodeHasKindOther() {
        assertEquals(ValidationErrorKind.OTHER, validationBO.validate("x", null, typed(DataTypes.STRING)).getKind());
        assertEquals(ValidationErrorKind.OTHER, validationBO.validate("x", 10L, null).getKind());
    }

    @Test
    void validValueHasNoKind() {
        ConnectorValidationResultDTO result = validationBO.validate("7", 10L, typed(DataTypes.INT));

        assertTrue(result.isValid());
        assertNull(result.getKind());
    }

    @Test
    void floatParseFailureHasReadableMessage() {
        ConnectorValidationResultDTO result = validationBO.validate("x", 10L, typed(DataTypes.FLOAT));

        assertEquals("Value x cannot be normalized to FLOAT for data type Test field", result.getMessage());
    }

    private static DataTypeNodeDTO typed(DataTypes type) {
        DataTypeNodeDTO result = new DataTypeNodeDTO();
        result.setName("Test field");
        result.setType(type);
        return result;
    }

    private static DataTypeNodeDTO required(DataTypes type) {
        DataTypeNodeDTO result = typed(type);
        result.setIsRequired(true);
        return result;
    }

    private static DataTypeNodeDTO categorical(String... options) {
        DataTypeNodeDTO result = typed(DataTypes.CATEGORICAL);
        result.setOptions(List.of(options));
        return result;
    }

    private static DataTypeNodeDTO withRule(DataTypes type, DataTypeValidationType rule, String validator) {
        DataTypeNodeDTO result = typed(type);
        DataTypeValidationDTO validation = new DataTypeValidationDTO();
        validation.setName(rule);
        validation.setValidator(validator);
        result.setValidations(List.of(validation));
        return result;
    }

    private DataTypeNodeDTO dataType(boolean required, boolean allowNullValues) {
        DataTypeNodeDTO result = new DataTypeNodeDTO();
        result.setName("Test field");
        result.setType(DataTypes.STRING);
        result.setIsRequired(required);
        result.setAllowNullValues(allowNullValues);
        return result;
    }
}
