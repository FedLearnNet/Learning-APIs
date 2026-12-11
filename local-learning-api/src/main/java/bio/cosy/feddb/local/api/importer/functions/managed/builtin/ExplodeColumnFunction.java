package bio.cosy.feddb.local.api.importer.functions.managed.builtin;

import bio.cosy.feddb.local.api.importer.functions.FunctionExecutionMode;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterDTO;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterType;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterUsage;
import bio.cosy.feddb.local.api.importer.functions.managed.AbstractManagedFunction;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Splits a cell holding several values joined by a separator (e.g. the RxNorm codes of a
 * combination drug written as {@code 861004+757712}) into one row per value.
 * <p>
 * The loader builds one list instance per source row, so values that belong together must share a
 * row. Per input row with more than one value:
 * <ul>
 *   <li>the original row keeps the first value in the column and all its other data;</li>
 *   <li>every further value adds a new row after it. That row has the same columns, all
 *       {@code null}, except the patient id and visit columns, the columns listed under
 *       {@code copy columns} (e.g. the start and end date of the prescription) and the value.</li>
 * </ul>
 * Rows with a single value are only trimmed. Empty parts are dropped. Use {@link SplitColumnFunction}
 * instead when the parts are different variables that belong in separate columns.
 */
@ApplicationScoped
public class ExplodeColumnFunction extends AbstractManagedFunction {

    static final String PATIENT_ID = "patient id";
    static final String VISIT_ID = "visit id";
    static final String VISIT_TIMESTAMP = "visit timestamp";
    static final String SOURCE = "source";
    static final String DELIMITER = "delimiter";
    static final String COPY_COLUMNS = "copy columns";

    @Override
    public String methodName() {
        return "Explode Column";
    }

    @Override
    public String description() {
        return "Split a cell with several values joined by a separator (e.g. '861004+757712') into one row per value. "
                + "Chosen columns, such as the dates belonging to the value, are copied to each new row.";
    }

    @Override
    public FunctionExecutionMode mode() {
        return FunctionExecutionMode.ROW;
    }

    @Override
    public List<FunctionParameterDTO> parameters() {
        return List.of(
                input(PATIENT_ID, true,
                        "The column with the patient ID. It is copied to every new row so each value stays with "
                                + "its patient."),
                input(VISIT_ID, false,
                        "The column with the visit ID, if there is one. It is copied to every new row."),
                input(VISIT_TIMESTAMP, false,
                        "The column with the visit date/time, if there is one. It is copied to every new row."),
                input(SOURCE, true,
                        "The column whose cells hold several values. Each value ends up in this column, one per row."),
                new FunctionParameterDTO(DELIMITER, FunctionParameterType.STRING, true, null,
                        "The separator, taken literally (no regular expression), e.g. +.",
                        null, FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(COPY_COLUMNS, FunctionParameterType.MAP, false, null,
                        "JSON array of further columns copied to every new row because they belong to each value, "
                                + "e.g. [\"start date\", \"end date\"]. All other columns stay empty in the new rows.",
                        null, FunctionParameterUsage.HYPERPARAMETER)
        );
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
        String patientColumn = columnOf(inputMapping, PATIENT_ID);
        if (patientColumn == null) {
            throw new IllegalArgumentException("Explode Column: pick the column with the patient ID for '"
                    + PATIENT_ID + "', so every new row stays with its patient.");
        }
        String sourceColumn = columnOf(inputMapping, SOURCE);
        if (sourceColumn == null) {
            throw new IllegalArgumentException("Explode Column: pick the column with the joined values for '"
                    + SOURCE + "'.");
        }
        Object rawDelimiter = hyperparams == null ? null : hyperparams.get(DELIMITER);
        String delimiter = rawDelimiter == null ? "" : String.valueOf(rawDelimiter);
        if (delimiter.isEmpty()) {
            throw new IllegalArgumentException("Explode Column: '" + DELIMITER + "' is empty, give the separator, "
                    + "e.g. +.");
        }
        Set<String> copiedColumns = new LinkedHashSet<>();
        copiedColumns.add(patientColumn);
        for (String input : List.of(VISIT_ID, VISIT_TIMESTAMP)) {
            String visitColumn = columnOf(inputMapping, input);
            if (visitColumn != null) {
                copiedColumns.add(visitColumn);
            }
        }
        copiedColumns.addAll(BuiltInFunctionSupport.readStringList(
                hyperparams == null ? null : hyperparams.get(COPY_COLUMNS), COPY_COLUMNS));
        copiedColumns.remove(sourceColumn);
        if (rows == null || rows.isEmpty()) {
            return rows;
        }

        Pattern separator = Pattern.compile(Pattern.quote(delimiter));
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        int added = 0;
        for (Map<String, Object> row : rows) {
            result.add(row);
            Object value = row.get(sourceColumn);
            if (BuiltInFunctionSupport.isBlank(value)) {
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (String part : separator.split(String.valueOf(value))) {
                if (!part.isBlank()) {
                    parts.add(part.strip());
                }
            }
            if (parts.isEmpty()) {
                row.put(sourceColumn, null);
                continue;
            }
            row.put(sourceColumn, parts.get(0));
            for (String part : parts.subList(1, parts.size())) {
                Map<String, Object> newRow = new LinkedHashMap<>();
                row.keySet().forEach(name -> newRow.put(name, null));
                copiedColumns.forEach(name -> newRow.put(name, row.get(name)));
                newRow.put(sourceColumn, part);
                result.add(newRow);
                added++;
            }
        }

        logInfo(String.format("Explode Column: added %d rows to %d rows", added, rows.size()), transformerId, runId);
        return result;
    }

    private static FunctionParameterDTO input(String name, boolean required, String description) {
        return new FunctionParameterDTO(name, FunctionParameterType.STRING, required, null, description, null,
                FunctionParameterUsage.INPUT);
    }

    /** The column an input is mapped to, or {@code null} when it is not mapped to a column. */
    private static String columnOf(Map<String, String> inputMapping, String input) {
        String spec = inputMapping == null ? null : inputMapping.get(input);
        if (spec == null || spec.isBlank()) {
            return null;
        }
        if (spec.startsWith(VALUE_PREFIX)) {
            throw new IllegalArgumentException("Explode Column: '" + input + "' needs a column, not a fixed value.");
        }
        return spec;
    }
}
