package unit.importer;

import bio.cosy.feddb.local.api.importer.functions.managed.builtin.ColumnArithmeticFunction;
import bio.cosy.feddb.local.api.importer.functions.managed.builtin.DateShiftFunction;
import bio.cosy.feddb.local.api.importer.functions.managed.builtin.ExplodeColumnFunction;
import bio.cosy.feddb.local.api.importer.functions.managed.builtin.GroupedWideToLongFunction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReshapeAndArithmeticFunctionsTest {

    // ---------- Column Arithmetic ----------

    @Test
    void columnArithmeticCountsNonZeroIntakes() {
        assertEquals("2", arithmetic("COUNT_NON_ZERO", Map.of(), "1", "0", "1"));
        assertEquals("1", arithmetic("COUNT_NON_ZERO", Map.of(), "1", "", null));
    }

    @Test
    void columnArithmeticCountsNonBlankCells() {
        assertEquals("2", arithmetic("COUNT_NON_BLANK", Map.of(), "1", "0", ""));
    }

    @Test
    void columnArithmeticLeavesRowsWithoutDataEmpty() {
        for (String operation : List.of("SUM", "COUNT_NON_ZERO", "COUNT_NON_BLANK", "DIVIDE")) {
            assertNull(arithmetic(operation, Map.of(), "", null, " "), operation);
        }
    }

    @Test
    void columnArithmeticReadsDecimalCommaOnlyWhenAccepted() {
        assertEquals("2.50", arithmetic("SUM", Map.of("accepted_decimal_points", "[\".\", \",\"]"), "1,5", "0", "1"));
        assertEquals("2.50", arithmetic("SUM", Map.of("accepted_decimal_points", List.of(",")), "1,5", "0", "1"));
        // By default only '.' is a decimal point, so "1,5" is not a number
        assertNull(arithmetic("SUM", Map.of(), "1,5", "0", "1"));
        assertEquals("2.50", arithmetic("SUM", Map.of(), "1.5", "0", "1"));
        // A '.' that is not accepted makes the value non-numeric as well
        assertNull(arithmetic("SUM", Map.of("accepted_decimal_points", "[\",\"]"), "1.5", "0", "1"));
        // Thousands separators are not supported: two decimal points are not a number
        assertNull(arithmetic("SUM", Map.of("accepted_decimal_points", "[\".\", \",\"]"), "1.000,5", "0", "1"));
    }

    @Test
    void columnArithmeticRejectsLongDecimalPoints() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> arithmetic("SUM", Map.of("accepted_decimal_points", "[\".,\"]"), "1", "0", "1"));
        assertTrue(error.getMessage().contains("single characters"), error.getMessage());
    }

    @Test
    void columnArithmeticNeedsEveryOperandUnlessBlankCountsAsZero() {
        assertNull(arithmetic("SUM", Map.of(), "1", "", "1"));
        assertEquals("2", arithmetic("SUM", Map.of("blank_as_zero", "true", "decimals", "0"), "1", "", "1"));
    }

    @Test
    void columnArithmeticSubtractsMultipliesAndDividesInOrder() {
        assertEquals("5.00", arithmetic("SUBTRACT", Map.of(), "10", "3", "2"));
        assertEquals("60", arithmetic("MULTIPLY", Map.of("decimals", 0), "10", "3", "2"));
        assertEquals("1.667", arithmetic("DIVIDE", Map.of("decimals", 3), "10", "3", "2"));
        assertNull(arithmetic("DIVIDE", Map.of(), "10", "0", "2"));
    }

    @Test
    void columnArithmeticAcceptsFixedValues() {
        Map<String, Object> row = row("ddd", "37.5");
        List<Map<String, Object>> result = new ColumnArithmeticFunction().apply(List.of(row), null,
                Map.of("ddd", "ddd", "days", "[VALUE]30"),
                Map.of("value", "per day"),
                Map.of("operands", "[\"ddd\", \"days\"]", "operation", "DIVIDE", "decimals", "2"),
                null, null, null);
        assertEquals("1.25", result.get(0).get("per day"));
    }

    @Test
    void columnArithmeticExplainsWrongSettings() {
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class,
                () -> arithmetic("POWER", Map.of(), "1", "2", "3"));
        assertTrue(unknown.getMessage().contains("COUNT_NON_ZERO"), unknown.getMessage());
        IllegalArgumentException empty = assertThrows(IllegalArgumentException.class,
                () -> new ColumnArithmeticFunction().apply(List.of(row("a", "1")), null, Map.of("a", "a"),
                        Map.of("value", "out"), Map.of("operands", "[]", "operation", "SUM"), null, null, null));
        assertTrue(empty.getMessage().contains("at least one operand"), empty.getMessage());
    }

    private static Object arithmetic(String operation, Map<String, Object> extra, Object morning, Object noon,
                                     Object evening) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("morgens", morning);
        row.put("mittags", noon);
        row.put("abends", evening);
        Map<String, Object> hyperparams = new HashMap<>(extra);
        hyperparams.put("operands", "[\"morning\", \"noon\", \"evening\"]");
        hyperparams.put("operation", operation);
        List<Map<String, Object>> result = new ColumnArithmeticFunction().apply(new ArrayList<>(List.of(row)), null,
                Map.of("morning", "morgens", "noon", "mittags", "evening", "abends"),
                Map.of("value", "result"), hyperparams, null, null, null);
        return result.get(0).get("result");
    }

    // ---------- Grouped Wide To Long ----------

    private static final String GROUPS = "{"
            + "\"Metformin\": {\"drug\": \"RxNorm Metformin\", \"start\": \"Start Metformin\", "
            + "\"morning\": \"Metformin morgens\", \"evening\": \"Metformin abends\"},"
            + "\"DPP4\": {\"drug\": \"RxNorm DPP4\", \"start\": \"Start DPP4\", \"morning\": \"DPP4 morgens\"},"
            + "\"GLP1\": {\"drug\": \"RxNorm GLP1\", \"dose text\": \"Dosis GLP1\"}}";

    @Test
    void groupedWideToLongAddsOneRowPerFilledGroup() {
        List<Map<String, Object>> rows = new ArrayList<>(List.of(medicationRow()));

        List<Map<String, Object>> result = new GroupedWideToLongFunction().apply(rows, null,
                Map.of("patient id", "pid", "visit timestamp", "Datum"),
                Map.of("drug", "rxnorm", "group name", "class"),
                Map.of("groups", GROUPS, "key fields", "[\"drug\"]"),
                null, null, null);

        // Metformin and GLP1 are filled; DPP4 only has a dose of 0 and no drug, so it adds no row
        assertEquals(3, result.size());
        Map<String, Object> original = result.get(0);
        assertEquals("male", original.get("sex"));
        assertEquals("2025-09-25", original.get("Datum"));
        assertFalse(original.containsKey("RxNorm Metformin"));
        assertFalse(original.containsKey("DPP4 morgens"));
        assertNull(original.get("rxnorm"));

        Map<String, Object> metformin = result.get(1);
        assertEquals("p1", metformin.get("pid"));
        assertEquals("2025-09-25", metformin.get("Datum"));
        assertNull(metformin.get("sex"));
        assertEquals("Metformin", metformin.get("class"));
        assertEquals("861007", metformin.get("rxnorm"));
        assertEquals("2025-01-01", metformin.get("start"));
        assertEquals("1", metformin.get("morning"));
        assertEquals("1", metformin.get("evening"));
        assertNull(metformin.get("dose text"));

        Map<String, Object> glp1 = result.get(2);
        assertEquals("GLP1", glp1.get("class"));
        assertEquals("2553802", glp1.get("rxnorm"));
        assertEquals("1mg/Woche", glp1.get("dose text"));
        assertNull(glp1.get("start"));
        assertNull(glp1.get("morning"));
    }

    @Test
    void groupedWideToLongWithoutKeyFieldsCountsAnyFilledField() {
        List<Map<String, Object>> rows = new ArrayList<>(List.of(medicationRow()));

        List<Map<String, Object>> result = new GroupedWideToLongFunction().apply(rows, null,
                Map.of("patient id", "pid"), null, Map.of("groups", GROUPS), null, null, null);

        // DPP4 now counts because its morning dose "0" is not blank
        assertEquals(4, result.size());
        assertEquals("DPP4", result.get(2).get("group name"));
        assertEquals("0", result.get(2).get("morning"));
    }

    @Test
    void groupedWideToLongExplainsWrongSettings() {
        GroupedWideToLongFunction function = new GroupedWideToLongFunction();
        List<Map<String, Object>> rows = new ArrayList<>(List.of(medicationRow()));
        Map<String, String> inputs = Map.of("patient id", "pid");

        for (Object groups : List.of("{}", "[\"Metformin\"]", "not json", "{\"Metformin\": \"RxNorm Metformin\"}")) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> function.apply(rows, null, inputs, null, Map.of("groups", groups), null, null, null));
            assertTrue(error.getMessage().contains("field name to column"), error.getMessage());
        }
        IllegalArgumentException noPatient = assertThrows(IllegalArgumentException.class,
                () -> function.apply(rows, null, Map.of(), null, Map.of("groups", GROUPS), null, null, null));
        assertTrue(noPatient.getMessage().contains("patient ID"), noPatient.getMessage());
    }

    private static Map<String, Object> medicationRow() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("pid", "p1");
        map.put("Datum", "2025-09-25");
        map.put("sex", "male");
        map.put("RxNorm Metformin", "861007");
        map.put("Start Metformin", "2025-01-01");
        map.put("Metformin morgens", "1");
        map.put("Metformin abends", "1");
        map.put("RxNorm DPP4", "");
        map.put("Start DPP4", null);
        map.put("DPP4 morgens", "0");
        map.put("RxNorm GLP1", "2553802");
        map.put("Dosis GLP1", "1mg/Woche");
        return map;
    }

    // ---------- Explode Column ----------

    @Test
    void explodeColumnAddsOneRowPerFurtherValue() {
        List<Map<String, Object>> rows = new ArrayList<>(List.of(
                comboRow("p1", "861004+757712", "2025-01-01"),
                comboRow("p2", "861007", "2025-02-01"),
                comboRow("p3", null, "2025-03-01")));

        List<Map<String, Object>> result = new ExplodeColumnFunction().apply(rows, null,
                Map.of("patient id", "pid", "source", "rxnorm"), null,
                Map.of("delimiter", "+", "copy columns", "[\"start\"]"), null, null, null);

        assertEquals(4, result.size());
        assertEquals("861004", result.get(0).get("rxnorm"));
        assertEquals("male", result.get(0).get("sex"));

        Map<String, Object> second = result.get(1);
        assertEquals("p1", second.get("pid"));
        assertEquals("757712", second.get("rxnorm"));
        assertEquals("2025-01-01", second.get("start"));
        assertNull(second.get("sex"));

        assertEquals("861007", result.get(2).get("rxnorm"));
        assertNull(result.get(3).get("rxnorm"));
    }

    @Test
    void explodeColumnDropsEmptyPartsAndTrims() {
        List<Map<String, Object>> rows = new ArrayList<>(List.of(comboRow("p1", " 1 ++ 2 +", "2025-01-01")));

        List<Map<String, Object>> result = new ExplodeColumnFunction().apply(rows, null,
                Map.of("patient id", "pid", "source", "rxnorm"), null, Map.of("delimiter", "+"), null, null, null);

        assertEquals(2, result.size());
        assertEquals("1", result.get(0).get("rxnorm"));
        assertEquals("2", result.get(1).get("rxnorm"));
        assertNull(result.get(1).get("start"));
    }

    @Test
    void explodeColumnExplainsWrongSettings() {
        ExplodeColumnFunction function = new ExplodeColumnFunction();
        List<Map<String, Object>> rows = new ArrayList<>(List.of(comboRow("p1", "1+2", null)));
        IllegalArgumentException noSource = assertThrows(IllegalArgumentException.class,
                () -> function.apply(rows, null, Map.of("patient id", "pid"), null, Map.of("delimiter", "+"),
                        null, null, null));
        assertTrue(noSource.getMessage().contains("source"), noSource.getMessage());
        IllegalArgumentException noDelimiter = assertThrows(IllegalArgumentException.class,
                () -> function.apply(rows, null, Map.of("patient id", "pid", "source", "rxnorm"), null, Map.of(),
                        null, null, null));
        assertTrue(noDelimiter.getMessage().contains("delimiter"), noDelimiter.getMessage());
    }

    private static Map<String, Object> comboRow(String pid, Object rxnorm, Object start) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("pid", pid);
        map.put("sex", "male");
        map.put("rxnorm", rxnorm);
        map.put("start", start);
        return map;
    }

    // ---------- Date Shift ----------

    @Test
    void dateShiftEstimatesYearOfBirthFromAge() {
        assertEquals("1970", dateShift("2025-09-25", "55", Map.of("direction", "SUBTRACT", "output_format", "%Y")));
    }

    @Test
    void dateShiftAddsMonthsAndDaysAndReadsDateTimes() {
        assertEquals("2026-02-28", dateShift("2026-01-31", "1", Map.of("unit", "MONTHS", "output_format", "%Y-%m-%d")));
        assertEquals("2025-10-05", dateShift("2025-09-25T15:13:14", "10", Map.of("unit", "DAYS")));
        assertEquals("2026-09-25", dateShift("2025-09-25", "[VALUE]1", Map.of()));
    }

    @Test
    void dateShiftLeavesUnreadableRowsEmpty() {
        assertNull(dateShift("", "55", Map.of("direction", "SUBTRACT")));
        assertNull(dateShift("2025-09-25", "n/a", Map.of("direction", "SUBTRACT")));
        assertNull(dateShift("not a date", "55", Map.of("direction", "SUBTRACT")));
    }

    private static Object dateShift(Object date, String amount, Map<String, Object> hyperparams) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("Datum", date);
        row.put("Alter", amount);
        String amountSpec = amount.startsWith("[VALUE]") ? amount : "Alter";
        List<Map<String, Object>> result = new DateShiftFunction().apply(new ArrayList<>(List.of(row)), null,
                Map.of("date", "Datum", "amount", amountSpec), Map.of("value", "shifted"), hyperparams,
                null, null, null);
        return result.get(0).get("shifted");
    }

    private static Map<String, Object> row(String key, Object value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }
}
