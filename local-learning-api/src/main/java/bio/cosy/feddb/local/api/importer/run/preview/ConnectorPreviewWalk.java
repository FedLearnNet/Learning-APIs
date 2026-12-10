package bio.cosy.feddb.local.api.importer.run.preview;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@AllArgsConstructor
public class ConnectorPreviewWalk {
    private ConnectorPreviewTransformationStageData stage;
    private String fingerprint;
    /** Step index to the reason an app step could not be applied. */
    private Map<Integer, String> failures;

    public List<Map<String, Object>> rows() {
        return stage.getRows();
    }

    public List<String> columns() {
        return stage.getColumns();
    }
}
