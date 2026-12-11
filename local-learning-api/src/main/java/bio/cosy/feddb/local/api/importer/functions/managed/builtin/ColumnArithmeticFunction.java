package bio.cosy.feddb.local.api.importer.functions.managed.builtin;

import bio.cosy.feddb.local.api.importer.functions.FunctionParameterDTO;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterType;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterUsage;
import bio.cosy.feddb.local.api.importer.functions.managed.AbstractManagedRowFunction;
import bio.cosy.feddb.local.api.importer.functions.managed.RowFunctionExecutionContext;
import jakarta.enterprise.context.ApplicationScoped;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Row-level built-in that combines several numeric columns into one value, e.g. the daily dose as
 * the sum of the morning, noon and evening doses, the number of intakes per day as the count of
 * those that are not zero, or a dose per day as an amount divided by a number of days.
 * <p>
 * Wiring (declarative, in the connector):
 * <ul>
 *   <li>{@code inputMapping}: maps each operand onto a column, or onto a fixed value with the
 *       {@code [VALUE]} prefix, e.g. {@code {"morning": "Metformin morgens", "factor": "[VALUE]7"}};</li>
 *   <li>{@code hyperparams.operands}: a JSON array of those operand names, in order (the order
 *       matters for SUBTRACT and DIVIDE);</li>
 *   <li>{@code hyperparams.operation}: SUM, SUBTRACT, MULTIPLY, DIVIDE, COUNT_NON_ZERO or
 *       COUNT_NON_BLANK;</li>
 *   <li>{@code returnMapping}: {@code {"value": "<target column>"}}.</li>
 * </ul>
 * A row where every operand is blank yields {@code null}, so rows of other tables or without the
 * data stay empty. A decimal comma ({@code 3,5}) is read as a decimal point.
 */
@ApplicationScoped
public class ColumnArithmeticFunction extends AbstractManagedRowFunction {

    static final String OPERANDS = "operands";
    static final String OPERATION = "operation";
    static final String DECIMALS = "decimals";
    static final String BLANK_AS_ZERO = "blank_as_zero";
    static final String VALUE = "value";

    private static final List<String> OPERATIONS =
            List.of("SUM", "SUBTRACT", "MULTIPLY", "DIVIDE", "COUNT_NON_ZERO", "COUNT_NON_BLANK");

    @Override
    public String methodName() {
        return "Column Arithmetic";
    }

    @Override
    public String description() {
        return "Combine several numeric columns into one value: sum, difference, product or quotient, or count how "
                + "many of them are not zero or not blank (e.g. intakes per day from morning/noon/evening doses).";
    }

    @Override
    public List<FunctionParameterDTO> parameters() {
        return List.of(
                new FunctionParameterDTO(OPERANDS, FunctionParameterType.MAP, true, null,
                        "JSON array of the operands, in order, e.g. [\"morning\", \"noon\", \"evening\"]. Map each "
                                + "operand in inputMapping onto its column, or onto a fixed number with [VALUE], e.g. "
                                + "{\"morning\": \"Metformin morgens\", \"factor\": \"[VALUE]7\"}.",
                        null, FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(OPERATION, FunctionParameterType.STRING, true, "SUM",
                        "SUM, SUBTRACT (first minus the others), MULTIPLY, DIVIDE (first divided by the others), "
                                + "COUNT_NON_ZERO or COUNT_NON_BLANK.",
                        OPERATIONS, FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(DECIMALS, FunctionParameterType.INTEGER, false, "2",
                        "Fractional digits to keep (0 yields a whole number). Not used by the counts.",
                        null, FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(BLANK_AS_ZERO, FunctionParameterType.BOOLEAN, false, "false",
                        "Whether a blank or non-numeric operand counts as 0. Otherwise SUM, SUBTRACT, MULTIPLY and "
                                + "DIVIDE yield an empty result as soon as one operand is blank.",
                        null, FunctionParameterUsage.HYPERPARAMETER)
        );
    }

    @Override
    public List<String> returnKeys() {
        return List.of(VALUE);
    }

    @Override
    public Map<String, Object> execute(RowFunctionExecutionContext context) {
        Map<String, Object> params = context.getParams();
        List<String> operands = BuiltInFunctionSupport.readStringList(params.get(OPERANDS), OPERANDS);
        if (operands.isEmpty()) {
            throw new IllegalArgumentException("Column Arithmetic: '" + OPERANDS + "' needs at least one operand, "
                    + "e.g. [\"morning\", \"noon\", \"evening\"].");
        }
        String operation = String.valueOf(params.getOrDefault(OPERATION, "SUM")).strip().toUpperCase(Locale.ROOT);
        if (!OPERATIONS.contains(operation)) {
            throw new IllegalArgumentException("Column Arithmetic: unknown '" + OPERATION + "' " + operation
                    + ", use one of " + String.join(", ", OPERATIONS) + ".");
        }
        boolean blankAsZero = Boolean.parseBoolean(String.valueOf(params.getOrDefault(BLANK_AS_ZERO, false)));
        Double rawDecimals = BuiltInFunctionSupport.toDouble(params.get(DECIMALS));
        int decimals = rawDecimals == null ? 2 : (int) Math.max(0, rawDecimals);

        List<Object> raw = new ArrayList<>(operands.size());
        for (String operand : operands) {
            raw.add(params.get(operand));
        }

        Map<String, Object> result = new HashMap<>();
        result.put(VALUE, compute(operation, raw, blankAsZero, decimals));
        return result;
    }

    static String compute(String operation, List<Object> raw, boolean blankAsZero, int decimals) {
        if (raw.stream().allMatch(BuiltInFunctionSupport::isBlank)) {
            return null;
        }
        if (operation.equals("COUNT_NON_BLANK")) {
            return String.valueOf(raw.stream().filter(value -> !BuiltInFunctionSupport.isBlank(value)).count());
        }
        List<BigDecimal> numbers = new ArrayList<>(raw.size());
        for (Object value : raw) {
            BigDecimal number = toNumber(value);
            if (number == null) {
                if (!blankAsZero && !operation.equals("COUNT_NON_ZERO")) {
                    return null;
                }
                number = BigDecimal.ZERO;
            }
            numbers.add(number);
        }
        if (operation.equals("COUNT_NON_ZERO")) {
            return String.valueOf(numbers.stream().filter(number -> number.signum() != 0).count());
        }

        BigDecimal value = numbers.get(0);
        for (BigDecimal next : numbers.subList(1, numbers.size())) {
            switch (operation) {
                case "SUM" -> value = value.add(next);
                case "SUBTRACT" -> value = value.subtract(next);
                case "MULTIPLY" -> value = value.multiply(next);
                case "DIVIDE" -> {
                    if (next.signum() == 0) {
                        return null;
                    }
                    value = value.divide(next, Math.max(decimals, 10), RoundingMode.HALF_UP);
                }
                default -> throw new IllegalStateException(operation);
            }
        }
        value = value.setScale(decimals, RoundingMode.HALF_UP);
        return decimals == 0 ? value.toBigInteger().toString() : value.toPlainString();
    }

    /** Reads a cell as a number, accepting a decimal comma; {@code null} when blank or not numeric. */
    static BigDecimal toNumber(Object value) {
        if (BuiltInFunctionSupport.isBlank(value)) {
            return null;
        }
        String text = String.valueOf(value).strip();
        if (text.indexOf(',') >= 0 && text.indexOf('.') < 0) {
            text = text.replace(',', '.');
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
