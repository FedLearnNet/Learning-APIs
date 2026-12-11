package unit.importer;

import bio.cosy.feddb.core.api.datamodler.datatype.DataTypeNodeDTO;
import bio.cosy.feddb.core.api.datamodler.datatype.DataTypes;
import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorMappingDTO;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorMappingMode;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorValueMappingConfigDTO;
import bio.cosy.feddb.local.api.importer.mapping.ConnectorValueTargetDTO;
import bio.cosy.feddb.local.api.importer.mapping.MappingBO;
import bio.cosy.feddb.local.api.importer.mapping.MappingRowResultDTO;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogBO;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogDTO;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogType;
import bio.cosy.feddb.local.api.importer.validation.ConnectorValidationBO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Patient errors written by the mapping step: one structured row per invalid cell, invalid values dropped. */
class MappingPatientErrorTest {

    private static final String ID_COLUMN = "Unique Patient ID";
    private static final long CATEGORY_NODE = 21L;
    private static final long AGE_NODE = 13L;

    private MappingBO mappingBO;
    private ConnectorRunPatientLogBO patientLogBO;
    private final Map<String, ConnectorMappingDTO> mappingByColumn = new HashMap<>();
    private final Map<Long, DataTypeNodeDTO> nodes = new HashMap<>();
    private final List<ConnectorMappingDTO> advancedMappings = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        mappingBO = new MappingBO();
        patientLogBO = mock(ConnectorRunPatientLogBO.class);
        inject(mappingBO, "validationBO", new ConnectorValidationBO());
        inject(mappingBO, "patientLogBO", patientLogBO);

        mappingByColumn.put(ID_COLUMN, mapping(ID_COLUMN, ID_COLUMN, null));
        mappingByColumn.put("cat", mapping("cat", "Category", CATEGORY_NODE));
        mappingByColumn.put("age", mapping("age", "Age", AGE_NODE));
        nodes.put(CATEGORY_NODE, categorical("Diabetes Type 1", "Diabetes Type 2"));
        nodes.put(AGE_NODE, typed(DataTypes.INT));
    }

    @Test
    void invalidCellIsLoggedOnceWithItsStructureAndDroppedFromTheEntries() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(ID_COLUMN, "P1");
        row.put("cat", "Diabetes Typ 1");
        row.put("age", "40");

        List<MappingRowResultDTO> results = apply(row);

        ConnectorRunPatientLogDTO error = singleError();
        assertEquals(7L, error.getRunId());
        assertEquals("P1", error.getPatientId());
        assertEquals(CATEGORY_NODE, error.getSchemaNodeId());
        assertEquals("cat", error.getSourceColumn());
        assertEquals("Diabetes Typ 1", error.getGivenValue());
        assertEquals(ValidationErrorKind.NOT_ALLOWED_VALUE, error.getErrorKind());
        assertEquals(ConnectorRunPatientLogType.MAPPING, error.getLogType());
        assertNull(error.getField());
        assertEquals(List.of(AGE_NODE), results.get(0).getEntries().stream().map(e -> e.getSchemaNodeId()).toList());
        assertEquals(1, results.get(0).getDroppedValueCount());
    }

    @Test
    void emptyCellOfARequiredNodeIsLoggedWithEmptyGivenValue() {
        DataTypeNodeDTO required = typed(DataTypes.INT);
        required.setIsRequired(true);
        nodes.put(AGE_NODE, required);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(ID_COLUMN, "P1");
        row.put("age", "");

        List<MappingRowResultDTO> results = apply(row);

        ConnectorRunPatientLogDTO error = singleError();
        assertEquals("", error.getGivenValue());
        assertEquals(ValidationErrorKind.REQUIRED, error.getErrorKind());
        assertTrue(results.get(0).getEntries().isEmpty());
    }

    @Test
    void validValuesAreKeptAndNothingIsLogged() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(ID_COLUMN, "P1");
        row.put("cat", "Diabetes Type 1");
        row.put("age", "40");

        List<MappingRowResultDTO> results = apply(row);

        verify(patientLogBO, never()).createPatientError(org.mockito.ArgumentMatchers.any());
        assertEquals(2, results.get(0).getEntries().size());
        assertEquals(0, results.get(0).getDroppedValueCount());
    }

    @Test
    void invalidValueOfAnAdvancedMappingNamesTheValueColumn() {
        ConnectorValueTargetDTO target = new ConnectorValueTargetDTO();
        target.setSourceValue("age_code");
        target.setValue("Age");
        target.setSchemaId(AGE_NODE);
        ConnectorValueMappingConfigDTO config = new ConnectorValueMappingConfigDTO();
        config.setMode(ConnectorMappingMode.VALUE_COLUMN);
        config.setMappingColumn("code");
        config.setValueColumn("measurement");
        config.setValueMappings(List.of(target));
        ConnectorMappingDTO advanced = new ConnectorMappingDTO();
        advanced.setColumn("code");
        advanced.setValueMappingConfig(config);
        advancedMappings.add(advanced);
        mappingByColumn.remove("age");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(ID_COLUMN, "P1");
        row.put("code", "age_code");
        row.put("measurement", "not a number");

        List<MappingRowResultDTO> results = apply(row);

        ConnectorRunPatientLogDTO error = singleError();
        assertEquals("measurement", error.getSourceColumn());
        assertEquals(AGE_NODE, error.getSchemaNodeId());
        assertEquals("not a number", error.getGivenValue());
        assertEquals(ValidationErrorKind.TYPE, error.getErrorKind());
        assertTrue(results.get(0).getEntries().isEmpty());
        assertEquals(1, results.get(0).getDroppedValueCount());
    }

    @Test
    void rowWithoutExternalIdLogsOnlyTheMissingIdRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("cat", "Diabetes Typ 1");
        row.put("age", "40");

        List<MappingRowResultDTO> results = apply(row);

        ConnectorRunPatientLogDTO error = singleError();
        assertEquals("Unknown", error.getPatientId());
        assertNull(error.getErrorKind());
        assertTrue(error.getMessage().startsWith("Missing external patient ID"), error.getMessage());
        assertEquals(1, results.get(0).getDroppedValueCount());
    }

    @Test
    void invalidCellBeforeTheIdColumnIsStillAttributedToThePatient() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("cat", "Diabetes Typ 1");
        row.put(ID_COLUMN, "P1");

        apply(row);

        assertEquals("P1", singleError().getPatientId());
    }

    private List<MappingRowResultDTO> apply(Map<String, Object> row) {
        return mappingBO.applyMapping(7L, List.of(row),
                new MappingBO.MappingContext(ID_COLUMN, mappingByColumn, nodes, advancedMappings));
    }

    private ConnectorRunPatientLogDTO singleError() {
        ArgumentCaptor<ConnectorRunPatientLogDTO> captor = ArgumentCaptor.forClass(ConnectorRunPatientLogDTO.class);
        verify(patientLogBO).createPatientError(captor.capture());
        return captor.getValue();
    }

    private static ConnectorMappingDTO mapping(String column, String mapping, Long schemaId) {
        ConnectorMappingDTO result = new ConnectorMappingDTO();
        result.setColumn(column);
        result.setMapping(mapping);
        result.setSchemaId(schemaId);
        return result;
    }

    private static DataTypeNodeDTO typed(DataTypes type) {
        DataTypeNodeDTO result = new DataTypeNodeDTO();
        result.setName("Test field");
        result.setType(type);
        return result;
    }

    private static DataTypeNodeDTO categorical(String... options) {
        DataTypeNodeDTO result = typed(DataTypes.CATEGORICAL);
        result.setOptions(List.of(options));
        return result;
    }

    private static void inject(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
