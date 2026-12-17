package bio.cosy.feddb.local.api.importer.run.preview;

import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;

import java.util.List;
import java.util.Map;

/** Runs one app-based transformer step on the rows of a preview. */
@FunctionalInterface
public interface AppStepRunner {

    List<Map<String, Object>> run(ConnectorTransformerDTO transformer, List<Map<String, Object>> rows);

    default boolean handles(ConnectorTransformerDTO transformer) {
        return true;
    }
}
