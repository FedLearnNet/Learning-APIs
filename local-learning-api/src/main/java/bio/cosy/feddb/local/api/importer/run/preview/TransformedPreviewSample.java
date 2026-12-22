package bio.cosy.feddb.local.api.importer.run.preview;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The preview rows after the transformer chain, with the reason of every step that could not be applied. */
public record TransformedPreviewSample(List<Map<String, Object>> rows,
                                       List<String> columns,
                                       Map<Integer, String> failures) {

    public TransformedPreviewSample {
        rows = List.copyOf(rows);
        columns = List.copyOf(columns);
        failures = Map.copyOf(failures);
    }

    public boolean applied(int stepIndex) {
        return !failures.containsKey(stepIndex);
    }

    /** Why the step was not applied, empty when it was. */
    public Optional<String> reasonFor(int stepIndex) {
        return Optional.ofNullable(failures.get(stepIndex));
    }
}
