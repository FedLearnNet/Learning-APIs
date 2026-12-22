package bio.cosy.feddb.local.api.importer.run.preview;

import bio.cosy.feddb.local.api.importer.connector.ConnectorConfigDTO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;

/**
 * The one place that turns a connector config into transformed preview rows for the mapping step, the
 * statistics and the validation, so they cannot disagree. Built-in transformers run in process; a Custom
 * code transformer runs in the container of its built image, the way an import runs it. The result of every
 * stage is cached by {@link ConnectorPreviewBO}, so a container starts only for a step whose input or
 * definition changed. A step that cannot run is reported as a warning and the rows keep its input.
 */
@ApplicationScoped
public class TransformedPreviewSampleBO {

    @Inject
    ConnectorPreviewBO previewBO;

    @Inject
    AppTransformerPreviewBO appTransformerPreviewBO;

    public PreviewResponseDTO preview(ConnectorConfigDTO config, String keycloakId) {
        return previewBO.preview(config, customCodeRunner(keycloakId));
    }

    public TransformedPreviewSample sample(ConnectorConfigDTO config, String keycloakId) {
        ConnectorPreviewWalk walk = previewBO.sample(config, customCodeRunner(keycloakId));
        return new TransformedPreviewSample(walk.rows(), walk.columns(), walk.getFailures());
    }

    public static boolean hasCodeTransformer(List<ConnectorTransformerDTO> transformers) {
        return transformers != null && transformers.stream()
                .anyMatch(transformer -> transformer != null && transformer.isAppBased() && transformer.isCodeTransformer());
    }

    // Store tools are not run in the preview: they run from their own step in the wizard.
    private AppStepRunner customCodeRunner(String keycloakId) {
        return new AppStepRunner() {
            @Override
            public List<Map<String, Object>> run(ConnectorTransformerDTO transformer, List<Map<String, Object>> rows) {
                return appTransformerPreviewBO.transformAppBased(transformer, rows, keycloakId, run -> {
                });
            }

            @Override
            public boolean handles(ConnectorTransformerDTO transformer) {
                return transformer.isCodeTransformer();
            }
        };
    }
}
