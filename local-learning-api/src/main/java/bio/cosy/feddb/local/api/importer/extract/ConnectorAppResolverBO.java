package bio.cosy.feddb.local.api.importer.extract;

import bio.cosy.feddb.core.api.app.FederatedAppDetailDTO;
import bio.cosy.feddb.core.api.app.config.ToolConfigDataType;
import bio.cosy.feddb.core.api.app.config.ToolInputConfigDTO;
import bio.cosy.feddb.local.api.importer.connector.input.AppBasedUploadSettingsDTO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import bio.cosy.feddb.local.services.GlobalAPIStoreService;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class ConnectorAppResolverBO {

    @Inject
    @RestClient
    GlobalAPIStoreService store;

    public void resolve(AppBasedUploadSettingsDTO settings) {
        if (settings == null) {
            return;
        }
        if (settings.getAppSlug() != null && !settings.getAppSlug().isBlank()) {
            FederatedAppDetailDTO app = resolveRunnableApp(settings.getAppSlug());
            settings.setAppVersionId(Math.toIntExact(app.getLatestVersionId()));
            settings.setAppImage(app.getImageName());
            return;
        }
        if ((settings.getAppImage() == null || settings.getAppImage().isBlank())
                && settings.getAppVersionId() != null) {
            String imageName = resolveImageByVersionId(Long.valueOf(settings.getAppVersionId()));
            if (imageName != null && !imageName.isBlank()) {
                settings.setAppImage(imageName);
            }
        }
    }

    private String resolveImageByVersionId(Long versionId) {
        FederatedAppDetailDTO app = store.getAppByVersion(versionId);
        if (app == null) {
            return null;
        }
        if (app.getImageName() != null && !app.getImageName().isBlank()) {
            return app.getImageName();
        }
        if (app.getVersions() != null) {
            return app.getVersions().stream()
                    .map(v -> v.getImageName())
                    .filter(img -> img != null && !img.isBlank())
                    .findFirst()
                    .orElse(null);
        }
        return null;
    }

    /** Returns declared input variable -> data type for the given app version, or empty if unavailable. */
    public Map<String, ToolConfigDataType> resolveInputTypes(Long appVersionId) {
        if (appVersionId == null) {
            return Map.of();
        }
        try {
            FederatedAppDetailDTO app = store.getAppByVersion(appVersionId);
            if (app == null) {
                return Map.of();
            }
            List<ToolInputConfigDTO> inputs = null;
            if (app.getAppConfig() != null && app.getAppConfig().getInput() != null) {
                inputs = app.getAppConfig().getInput();
            } else if (app.getVersions() != null) {
                inputs = app.getVersions().stream()
                        .filter(v -> v.getAppConfig() != null && v.getAppConfig().getInput() != null)
                        .map(v -> v.getAppConfig().getInput())
                        .findFirst()
                        .orElse(null);
            }
            if (inputs == null || inputs.isEmpty()) {
                return Map.of();
            }
            Map<String, ToolConfigDataType> types = new LinkedHashMap<>();
            for (ToolInputConfigDTO input : inputs) {
                if (input.getType() == null) {
                    continue;
                }
                String key = input.getVariableName() != null && !input.getVariableName().isBlank()
                        ? input.getVariableName()
                        : input.getName();
                if (key != null && !key.isBlank()) {
                    types.put(key, input.getType());
                }
            }
            return types;
        } catch (Exception e) {
            Log.debugf(e, "Could not resolve declared input types for app version %d", appVersionId);
            return Map.of();
        }
    }

    public void resolve(ConnectorTransformerDTO transformer) {
        if (transformer == null || transformer.getAppSlug() == null || transformer.getAppSlug().isBlank()) {
            return;
        }
        FederatedAppDetailDTO app = resolveRunnableApp(transformer.getAppSlug());
        transformer.setAppVersionId(app.getLatestVersionId());
        transformer.setAppImage(app.getImageName());
    }

    private FederatedAppDetailDTO resolveRunnableApp(String slug) {
        FederatedAppDetailDTO app = store.getApp(slug);
        if (app == null || app.getLatestVersionId() == null
                || app.getImageName() == null || app.getImageName().isBlank()) {
            throw new IllegalStateException("Connector app '" + slug
                    + "' has no runnable version yet. Wait for its platform import/build to finish and retry the connector run.");
        }
        return app;
    }
}
