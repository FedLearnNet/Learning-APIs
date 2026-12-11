package bio.cosy.feddb.local.api.importer.functions.managed.builtin;

import bio.cosy.feddb.local.api.importer.functions.FunctionParameterDTO;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterType;
import bio.cosy.feddb.local.api.importer.functions.FunctionParameterUsage;
import bio.cosy.feddb.local.api.importer.functions.managed.AbstractManagedRowFunction;
import bio.cosy.feddb.local.api.importer.functions.managed.RowFunctionExecutionContext;
import jakarta.enterprise.context.ApplicationScoped;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Row-level built-in that moves a date by an amount of years, months or days taken from another
 * column or a fixed value, e.g. an estimated year of birth as the visit date minus the age in
 * years ({@code output_format: %Y}).
 * <p>
 * Wiring: map {@code date} onto the date column and {@code amount} onto the column with the
 * amount, or onto a fixed number with {@code [VALUE]}, and write the result back through
 * {@code returnMapping: {"value": "<target column>"}}. Rows where the date or the amount is blank or
 * unreadable yield {@code null}, which the mapping stage skips. The amount is rounded to whole
 * units.
 */
@ApplicationScoped
public class DateShiftFunction extends AbstractManagedRowFunction {

    static final String DATE = "date";
    static final String AMOUNT = "amount";
    static final String UNIT = "unit";
    static final String DIRECTION = "direction";
    static final String DATE_FORMAT = "date_format";
    static final String OUTPUT_FORMAT = "output_format";
    static final String VALUE = "value";

    private static final String DEFAULT_FORMAT = "%Y-%m-%d";

    @Override
    public String methodName() {
        return "Date Shift";
    }

    @Override
    public String description() {
        return "Add or subtract an amount of years, months or days, taken from a column or a fixed value, to or from "
                + "a date (e.g. estimated year of birth = visit date minus age, with output format %Y).";
    }

    @Override
    public List<FunctionParameterDTO> parameters() {
        return List.of(
                new FunctionParameterDTO(DATE, FunctionParameterType.OBJECT, true, null,
                        "The date to shift; map this parameter to the source column.",
                        null, FunctionParameterUsage.INPUT),
                new FunctionParameterDTO(AMOUNT, FunctionParameterType.OBJECT, true, null,
                        "The amount to shift by; map it to a column (e.g. age in years) or to a fixed number with "
                                + "[VALUE], e.g. [VALUE]1. Rounded to whole units.",
                        null, FunctionParameterUsage.INPUT),
                new FunctionParameterDTO(UNIT, FunctionParameterType.STRING, false, "YEARS",
                        "Unit of the amount.", List.of("YEARS", "MONTHS", "DAYS"),
                        FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(DIRECTION, FunctionParameterType.STRING, false, "ADD",
                        "Whether the amount is added to or subtracted from the date.", List.of("ADD", "SUBTRACT"),
                        FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(DATE_FORMAT, FunctionParameterType.STRING, false, DEFAULT_FORMAT,
                        "Format of the date column, Python-style (e.g. %Y-%m-%d) or Java-style. ISO dates and "
                                + "date-times are always understood.",
                        null, FunctionParameterUsage.HYPERPARAMETER),
                new FunctionParameterDTO(OUTPUT_FORMAT, FunctionParameterType.STRING, false, DEFAULT_FORMAT,
                        "Format to write, e.g. %Y-%m-%d for an ISO date or %Y for the year only.",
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
        DateTimeFormatter inputFormatter = BuiltInFunctionSupport.resolveFormatter(
                params.getOrDefault(DATE_FORMAT, DEFAULT_FORMAT), DEFAULT_FORMAT);
        DateTimeFormatter outputFormatter = BuiltInFunctionSupport.resolveFormatter(
                params.getOrDefault(OUTPUT_FORMAT, DEFAULT_FORMAT), DEFAULT_FORMAT);
        String unit = String.valueOf(params.getOrDefault(UNIT, "YEARS")).strip().toUpperCase(Locale.ROOT);
        String direction = String.valueOf(params.getOrDefault(DIRECTION, "ADD")).strip().toUpperCase(Locale.ROOT);
        if (!List.of("ADD", "SUBTRACT").contains(direction)) {
            throw new IllegalArgumentException("Date Shift: unknown '" + DIRECTION + "' " + direction
                    + ", use ADD or SUBTRACT.");
        }

        Map<String, Object> result = new HashMap<>();
        result.put(VALUE, null);
        LocalDateTime date = BuiltInFunctionSupport.toDateTime(params.get(DATE), inputFormatter);
        BigDecimal amount = ColumnArithmeticFunction.toNumber(params.get(AMOUNT),
                ColumnArithmeticFunction.DEFAULT_DECIMAL_POINTS);
        if (date == null || amount == null) {
            return result;
        }
        long whole = amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
        if (direction.equals("SUBTRACT")) {
            whole = -whole;
        }
        LocalDateTime shifted = switch (unit) {
            case "YEARS" -> date.plusYears(whole);
            case "MONTHS" -> date.plusMonths(whole);
            case "DAYS" -> date.plusDays(whole);
            default -> throw new IllegalArgumentException("Date Shift: unknown '" + UNIT + "' " + unit
                    + ", use YEARS, MONTHS or DAYS.");
        };
        result.put(VALUE, outputFormatter.format(shifted));
        return result;
    }
}
