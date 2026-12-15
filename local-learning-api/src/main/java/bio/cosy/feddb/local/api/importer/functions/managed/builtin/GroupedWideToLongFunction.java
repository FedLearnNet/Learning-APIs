package bio.cosy.feddb.local.api.importer.functions.managed.builtin;

import bio.cosy.feddb.local.api.importer.functions.FunctionExecutionMode;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterDTO;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterType;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterUsage;
import bio.cosy.feddb.local.api.importer.functions.managed.AbstractManagedFunction;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a wide table in which each item has a block of columns (e.g. one block per drug class
 * with drug code, start date, end date and morning/noon/evening doses) into one row per item.
 * <p>
 * It is the multi-column form of {@link WideToLongFunction} and follows the same rules, because
 * the loader builds one list instance per source row:
 * <ul>
 *   <li>the original row is kept with all group columns removed, so its other data is loaded
 *       exactly once;</li>
 *   <li>every filled group adds a new row after it. That row has the same columns, all
 *       {@code null}, except the patient id and visit columns, the group name and the group's
 *       fields.</li>
 * </ul>
 * A group is filled when at least one of its key fields (by default: any of its fields) is not
 * blank. Each field name is an output; the return mapping can rename it, otherwise the field name
 * itself becomes the column.
 */
@ApplicationScoped
public class GroupedWideToLongFunction extends AbstractManagedFunction {

    static final String PATIENT_ID = "patient id";
    static final String VISIT_ID = "visit id";
    static final String VISIT_TIMESTAMP = "visit timestamp";
    static final String GROUPS = "groups";
    static final String KEY_FIELDS = "key fields";
    static final String GROUP_NAME = "group name";

    private static final String EXAMPLE = "{\"Metformin\": {\"drug\": \"RxNorm Metformin\", \"start\": "
            + "\"Startdatum Metformin\", \"morning\": \"Metformin morgens\"}, \"DPP4\": {\"drug\": \"RxNorm DPP4\", "
            + "\"start\": \"Startdatum DPP4\", \"morning\": \"DPP4 morgens\"}}";

    @Override
    public String methodName() {
        return "Grouped Wide To Long";
    }

    @Override
    public String description() {
        return "Turn a table with a block of columns per item (e.g. per drug class: code, start date, end date, doses) "
                + "into one row per item. Each new row gets the group name and the group's fields under shared names, "
                + "so they can be mapped to the schema like any other list.";
    }

    @Override
    public FunctionExecutionMode mode() {
        return FunctionExecutionMode.ROW;
    }

    @Override
    public List<FunctionParameterDTO> parameters() {
        return List.of(
                input(PATIENT_ID, true,
                        "The column with the patient ID. It is copied to every new row so each item stays with "
                                + "its patient."),
                input(VISIT_ID, false,
                        "The column with the visit ID, if there is one. It is copied to every new row."),
                input(VISIT_TIMESTAMP, false,
                        "The column with the visit date/time, if there is one. It is copied to every new row."),
                new FunctionParameterDTO(GROUPS, FunctionParameterType.MAP, true, null,
                        "The groups: for each group name an object from field name to column. Use the same field "
                                + "names in every group, they become the output columns. Example: " + EXAMPLE
                                + ". A field that a group does not have stays empty in that group's row.",
                        null, FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(KEY_FIELDS, FunctionParameterType.MAP, false, null,
                        "JSON array of the fields that decide whether a group is filled, e.g. [\"drug\"]. Without "
                                + "it, any filled field adds a row; with it, a block of only doses of 0 does not.",
                        null, FunctionParameterUsage.HYPERPARAMETER)
        );
    }

    @Override
    public List<String> returnKeys() {
        return List.of(GROUP_NAME);
    }

    @Override
    public List<Map<String, Object>> apply(List<Map<String, Object>> rows,
                                           String column,
                                           Map<String, String> inputMapping,
                                           Map<String, String> returnMapping,
                                           Map<String, Object> hyperparams,
                                           String cohortId,
                                           Long transformerId,
                                           Long runId) {
        Map<String, Map<String, String>> groups = readGroups(hyperparams == null ? null : hyperparams.get(GROUPS));
        List<String> keyFields = BuiltInFunctionSupport.readStringList(
                hyperparams == null ? null : hyperparams.get(KEY_FIELDS), KEY_FIELDS);
        String patientColumn = columnOf(inputMapping, PATIENT_ID);
        if (patientColumn == null) {
            throw new IllegalArgumentException("Grouped Wide To Long: pick the column with the patient ID for '"
                    + PATIENT_ID + "', so every new row stays with its patient.");
        }
        List<String> copiedColumns = new ArrayList<>();
        copiedColumns.add(patientColumn);
        for (String input : List.of(VISIT_ID, VISIT_TIMESTAMP)) {
            String visitColumn = columnOf(inputMapping, input);
            if (visitColumn != null) {
                copiedColumns.add(visitColumn);
            }
        }
        if (rows == null || rows.isEmpty()) {
            return rows;
        }

        Set<String> fields = new LinkedHashSet<>();
        Set<String> groupColumns = new LinkedHashSet<>();
        groups.values().forEach(group -> {
            fields.addAll(group.keySet());
            groupColumns.addAll(group.values());
        });
        copiedColumns.forEach(groupColumns::remove);
        logMissingColumns(rows, groupColumns, transformerId, runId);

        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        int added = 0;
        for (Map<String, Object> row : rows) {
            Map<String, Object> copied = new LinkedHashMap<>();
            copiedColumns.forEach(name -> copied.put(name, row.get(name)));

            List<Map<String, Object>> newRows = new ArrayList<>();
            for (Map.Entry<String, Map<String, String>> group : groups.entrySet()) {
                Map<String, String> groupFields = group.getValue();
                if (!isFilled(row, groupFields, keyFields)) {
                    continue;
                }
                Map<String, Object> outputs = new LinkedHashMap<>();
                outputs.put(GROUP_NAME, group.getKey());
                for (String field : fields) {
                    String source = groupFields.get(field);
                    Object value = source == null ? null : row.get(source);
                    outputs.put(field, BuiltInFunctionSupport.isBlank(value) ? null : value);
                }
                newRows.add(outputs);
            }

            groupColumns.forEach(row::remove);
            // Same columns on every row for the preview; an output mapped onto an existing column keeps its data
            row.putIfAbsent(outputColumn(GROUP_NAME, returnMapping), null);
            fields.forEach(field -> row.putIfAbsent(outputColumn(field, returnMapping), null));
            result.add(row);

            for (Map<String, Object> outputs : newRows) {
                Map<String, Object> newRow = new LinkedHashMap<>();
                row.keySet().forEach(name -> newRow.put(name, null));
                newRow.putAll(copied);
                outputs.forEach((key, value) -> newRow.put(outputColumn(key, returnMapping), value));
                result.add(newRow);
            }
            added += newRows.size();
        }

        logInfo(String.format("Grouped Wide To Long: added %d item rows to %d rows", added, rows.size()),
                transformerId, runId);
        return result;
    }

    private static boolean isFilled(Map<String, Object> row, Map<String, String> groupFields, List<String> keyFields) {
        for (Map.Entry<String, String> field : groupFields.entrySet()) {
            if (!keyFields.isEmpty() && !keyFields.contains(field.getKey())) {
                continue;
            }
            if (!BuiltInFunctionSupport.isBlank(row.get(field.getValue()))) {
                return true;
            }
        }
        return false;
    }

    private static FunctionParameterDTO input(String name, boolean required, String description) {
        return new FunctionParameterDTO(name, FunctionParameterType.STRING, required, null, description, null,
                FunctionParameterUsage.INPUT);
    }

    /** Reads the group name → (field → column) object, keeping the order the user wrote it in. */
    static Map<String, Map<String, String>> readGroups(Object raw) {
        if (raw instanceof List<?> || raw instanceof String text && text.strip().startsWith("[")) {
            throw invalidGroups("it is a list, but it needs an object per group");
        }
        Map<String, Object> parsed;
        try {
            parsed = BuiltInFunctionSupport.readJson(raw, new TypeReference<LinkedHashMap<String, Object>>() {
            }, GROUPS);
        } catch (IllegalArgumentException e) {
            throw invalidGroups("it could not be read");
        }
        if (parsed == null || parsed.isEmpty()) {
            throw invalidGroups("no groups are given");
        }
        Map<String, Map<String, String>> groups = new LinkedHashMap<>();
        for (Map.Entry<String, Object> group : parsed.entrySet()) {
            String name = group.getKey().strip();
            if (name.isEmpty()) {
                throw invalidGroups("one group has no name");
            }
            if (!(group.getValue() instanceof Map<?, ?> rawFields) || rawFields.isEmpty()) {
                throw invalidGroups("group '" + name + "' needs an object from field name to column");
            }
            Map<String, String> fields = new LinkedHashMap<>();
            for (Map.Entry<?, ?> field : rawFields.entrySet()) {
                String fieldName = String.valueOf(field.getKey()).strip();
                String columnName = field.getValue() == null ? "" : String.valueOf(field.getValue()).strip();
                if (fieldName.isEmpty() || columnName.isEmpty() || "null".equals(columnName)) {
                    continue;
                }
                fields.put(fieldName, columnName);
            }
            if (fields.isEmpty()) {
                throw invalidGroups("group '" + name + "' has no field with a column");
            }
            groups.put(name, fields);
        }
        return groups;
    }

    private static IllegalArgumentException invalidGroups(String reason) {
        return new IllegalArgumentException("Grouped Wide To Long: '" + GROUPS + "' is not valid, " + reason
                + ". Write each group name, a colon, then an object from field name to column, e.g. " + EXAMPLE);
    }

    /** The column an input is mapped to, or {@code null} when it is not mapped to a column. */
    private static String columnOf(Map<String, String> inputMapping, String input) {
        String spec = inputMapping == null ? null : inputMapping.get(input);
        if (spec == null || spec.isBlank()) {
            return null;
        }
        if (spec.startsWith(VALUE_PREFIX)) {
            throw new IllegalArgumentException("Grouped Wide To Long: '" + input + "' needs a column, not a fixed value.");
        }
        return spec;
    }

    /** The column an output is written to: its return mapping, else the output's own name. */
    private static String outputColumn(String key, Map<String, String> returnMapping) {
        String target = returnMapping == null ? null : returnMapping.get(key);
        return target == null || target.isBlank() ? key : target;
    }

    private void logMissingColumns(List<Map<String, Object>> rows, Set<String> groupColumns,
                                   Long transformerId, Long runId) {
        Set<String> known = new LinkedHashSet<>();
        rows.forEach(row -> known.addAll(row.keySet()));
        Set<String> missing = new LinkedHashSet<>(groupColumns);
        missing.removeAll(known);
        if (!missing.isEmpty()) {
            logInfo("Grouped Wide To Long: no column named " + String.join(", ", missing), transformerId, runId);
        }
    }
}
