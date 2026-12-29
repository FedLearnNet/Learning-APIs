package eval.agent.etl.pojo;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * One target field of one dataset, a row of acetl-fields.csv.
 */
@Data
@NoArgsConstructor
public class AcetlFieldResult {

    public static final List<String> HEADER = List.of("task", "benchmark", "dataset", "target_name", "expected", "mapped",
            "verdict", "transformation", "values_equal", "rejected", "seconds", "model_calls", "questions", "validations",
            "source");
    public static final String NAMES = "|";

    // matching or harmonization
    private String task;
    private String benchmark;
    private String dataset;
    private String targetName;
    // Original names of the ground truth
    private List<String> expected;
    // Source columns the chain of the agent reads
    private List<String> mapped;
    private AcetlVerdict verdict;
    private String transformation;
    // Harmonization only: share of the original rows whose harmonized value is the original one
    private Double valuesEqual;
    // Harmonization only: harmonized values the data type of the reference column rejected
    private Integer rejected;
    private Double seconds;
    private Integer modelCalls;
    private Integer questions;
    private Integer validations;
    // direct, built-in, store tool, saved code, new code or not found
    private String source;

    public List<String> cells() {
        return Stream.of(task, benchmark, dataset, targetName, String.join(NAMES, expected), String.join(NAMES, mapped),
                        verdict, transformation, valuesEqual, rejected, seconds, modelCalls, questions, validations, source)
                .map(value -> Objects.toString(value, ""))
                .toList();
    }
}
