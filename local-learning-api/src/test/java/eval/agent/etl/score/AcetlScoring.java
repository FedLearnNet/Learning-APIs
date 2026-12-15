package eval.agent.etl.score;

import bio.cosy.feddb.core.helper.ResourceLoader;
import bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageDTO;
import bio.cosy.feddb.local.agent.etl.transform.model.ConnectorSelectedTransformer;
import bio.cosy.feddb.local.agent.etl.transform.organizer.TransformerOrganizer;
import bio.cosy.feddb.local.api.harmonization.HarmonizationProfileHelper;
import bio.cosy.feddb.local.api.importer.connector.ConnectorHelper;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import eval.agent.etl.pojo.AcetlDataset;
import eval.agent.etl.pojo.AcetlEffort;
import eval.agent.etl.pojo.AcetlFieldResult;
import eval.agent.etl.pojo.AcetlSuggestion;
import eval.agent.etl.pojo.AcetlVerdict;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compares the answer of the agent with the ground truth of a dataset. The truth names per target field the original
 * columns it is taken from; one column can hold several fields and a field can come from several columns. A field is
 * correct when the chain of the agent reads one of them, followed back through the columns other transformers made.
 */
public final class AcetlScoring {

    private static final String KEY = "encounter_id";
    private static final String MISSING = "?";

    private AcetlScoring() {
    }

    /** Target name -> original names, from a CSV original_name,target_name (the benchmarks name the columns otherwise). */
    public static Map<String, Set<String>> truth(String path) {
        Map<String, Set<String>> truth = new LinkedHashMap<>();
        try (Reader reader = Files.newBufferedReader(resource(path).toPath())) {
            for (CSVRecord row : CSVFormat.DEFAULT.builder().setSkipHeaderRecord(true).setHeader().get().parse(reader)) {
                truth.computeIfAbsent(row.get(1).strip(), target -> new LinkedHashSet<>()).add(column(row.get(0)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return truth;
    }

    /** One row per node the agent answered, plus a missed one for every field of the truth it never answered. */
    public static List<AcetlFieldResult> score(String task, AcetlDataset dataset, AcetlSuggestion suggestion,
                                               Set<String> sourceColumns) {
        Map<String, Set<String>> truth = truth(dataset.getTruthPath());
        Set<String> columns = sourceColumns.stream().map(AcetlScoring::column).collect(Collectors.toSet());
        Map<String, Set<String>> madeFrom = new HashMap<>();
        suggestion.getConnector().getTransformer().forEach(transformer -> ConnectorHelper.transformerOutputs(transformer)
                .forEach(output -> madeFrom.computeIfAbsent(column(output), column -> new HashSet<>())
                        .addAll(ConnectorHelper.transformerInputs(transformer).stream().map(AcetlScoring::column).toList())));
        Map<String, AcetlEffort> efforts = suggestion.getEffort().stream()
                .collect(Collectors.toMap(AcetlEffort::getNode, Function.identity(), (first, second) -> second));
        List<AcetlFieldResult> results = new ArrayList<>();
        Set<String> answered = new HashSet<>();
        for (TransformerAssistantMessageDTO node : suggestion.getNodes()) {
            String target = target(node.getMappingPath(), truth.keySet());
            answered.add(target);
            ConnectorSelectedTransformer selected = node.getSelectedTransformer();
            boolean found = selected != null && selected.isFoundTransformer();
            List<String> expected = List.copyOf(truth.getOrDefault(target, Set.of()));
            List<String> mapped = found ? sourceColumns(selected, columns, madeFrom) : List.of();
            AcetlFieldResult result = result(task, dataset, target, expected, mapped, verdict(expected, mapped, found),
                    transformation(selected));
            Optional.ofNullable(efforts.get(node.getMappingPath())).ifPresent(effort -> addEffort(result, effort));
            results.add(result);
        }
        truth.forEach((target, expected) -> {
            if (!answered.contains(target)) {
                results.add(result(task, dataset, target, List.copyOf(expected), List.of(), AcetlVerdict.MISSED, "not answered"));
            }
        });
        return results;
    }

    /** The LLM failed on a node, e.g. as its server was down: the dataset is evaluated again. */
    public static boolean failed(List<AcetlFieldResult> fields) {
        return fields.stream().anyMatch(field -> field.getTransformation().startsWith("not found: " + TransformerOrganizer.SELECTION_FAILED));
    }

    /** Share of the original rows whose value in the column is the harmonized one, joined on encounter_id. */
    public static double valuesEqual(Map<String, Map<String, String>> original, Map<String, Map<String, String>> harmonized,
                                     String column) {
        return original.isEmpty() ? 0 : (double) original.entrySet().stream()
                .filter(row -> harmonized.containsKey(row.getKey()) && Objects.equals(
                        normalize(row.getValue().get(column)), normalize(harmonized.get(row.getKey()).get(column))))
                .count() / original.size();
    }

    /** The rows of a comma separated file by encounter_id. */
    public static Map<String, Map<String, String>> rowsByKey(File file) {
        try (Reader reader = Files.newBufferedReader(file.toPath())) {
            return CSVFormat.DEFAULT.builder().setHeader().get().parse(reader).stream()
                    .map(CSVRecord::toMap)
                    .collect(Collectors.toMap(row -> Objects.toString(normalize(row.get(KEY)), ""), Function.identity(),
                            (first, second) -> first, LinkedHashMap::new));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static File resource(String path) {
        try {
            return ResourceLoader.loadAsFile(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // The field of the truth a mapping path ends with, e.g. age_at_diagnosis of GDC.age_at_diagnosis; the path itself
    // for a field the truth does not list
    public static String target(String path, Set<String> targets) {
        String mappingPath = Objects.toString(path, "");
        return targets.stream()
                .filter(target -> mappingPath.equals(target) || mappingPath.endsWith("." + target))
                .max(Comparator.comparingInt(String::length))
                .orElse(mappingPath);
    }

    // Stripped like the importer reads a header (McDermott's age column ends with a tab), without the table of a
    // merged MIMIC-IV column, <table>::<column>
    private static String column(String name) {
        String stripped = name.strip();
        int table = stripped.lastIndexOf("::");
        return table < 0 ? stripped : stripped.substring(table + 2);
    }

    private static AcetlVerdict verdict(List<String> expected, List<String> mapped, boolean found) {
        if (!found) {
            return expected.isEmpty() ? AcetlVerdict.EMPTY : AcetlVerdict.MISSED;
        }
        if (expected.isEmpty()) {
            return AcetlVerdict.EXTRA;
        }
        return mapped.stream().anyMatch(expected::contains) ? AcetlVerdict.CORRECT : AcetlVerdict.WRONG_COLUMN;
    }

    private static List<String> sourceColumns(ConnectorSelectedTransformer selected, Set<String> columns,
                                              Map<String, Set<String>> madeFrom) {
        Deque<String> open = Stream.concat(Stream.of(selected.getMappedColumn()), selected.getSelectedTransformers().stream()
                        .flatMap(transformer -> ConnectorHelper.transformerInputs(transformer).stream()))
                .filter(Objects::nonNull)
                .map(AcetlScoring::column)
                .collect(Collectors.toCollection(ArrayDeque::new));
        Set<String> seen = new LinkedHashSet<>();
        while (!open.isEmpty()) {
            String column = open.pop();
            if (seen.add(column) && !columns.contains(column)) {
                open.addAll(madeFrom.getOrDefault(column, Set.of()));
            }
        }
        return seen.stream().filter(columns::contains).toList();
    }

    private static String transformation(ConnectorSelectedTransformer selected) {
        if (selected == null || !selected.isFoundTransformer()) {
            return selected == null ? "nothing" : "not found: " + selected.getNeededTransformerFunction();
        }
        return "'" + selected.getMappedColumn() + "'" + (selected.getSelectedTransformers().isEmpty() ? " directly"
                : " with " + selected.getSelectedTransformers().stream()
                .map(ConnectorTransformerDTO::getMethodName)
                .collect(Collectors.joining(", ")));
    }

    private static AcetlFieldResult result(String task, AcetlDataset dataset, String target, List<String> expected,
                                           List<String> mapped, AcetlVerdict verdict, String transformation) {
        AcetlFieldResult result = new AcetlFieldResult();
        result.setTask(task);
        result.setBenchmark(dataset.getBenchmark());
        result.setDataset(dataset.getName());
        result.setTargetName(target);
        result.setExpected(expected);
        result.setMapped(mapped);
        result.setVerdict(verdict);
        result.setTransformation(transformation);
        return result;
    }

    private static void addEffort(AcetlFieldResult result, AcetlEffort effort) {
        result.setSeconds(effort.getDurationMs() / 1000.0);
        result.setModelCalls(effort.getModelCalls());
        result.setQuestions(effort.getQuestions());
        result.setValidations(effort.getValidations());
        result.setSource(effort.getSource());
    }

    private static String normalize(Object value) {
        String text = StringUtils.unwrap(Objects.toString(value, "").strip(), '\'').strip();
        if (text.isEmpty() || text.equals(HarmonizationProfileHelper.EMPTY) || text.equals(MISSING)) {
            return null;
        }
        try {
            return new BigDecimal(text).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return text;
        }
    }
}
