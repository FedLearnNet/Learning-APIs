package bio.cosy.feddb.local.api.importer.run;

import bio.cosy.feddb.core.api.app.FederatedAppDetailDTO;
import bio.cosy.feddb.core.api.app.config.ToolConfigDataType;
import bio.cosy.feddb.core.api.app.config.ToolInputConfigDTO;
import bio.cosy.feddb.local.api.cohort.CohortAO;
import bio.cosy.feddb.local.api.file.FileBO;
import bio.cosy.feddb.local.api.importer.extract.ConnectorAppResolverBO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerAO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunEntity;
import bio.cosy.feddb.local.execution.run.ExecutionRunMapper;
import bio.cosy.feddb.local.execution.run.WorkflowExecutionBO;
import bio.cosy.feddb.local.services.GlobalAPIStoreService;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class ConnectorAppRunSetupBO {

    @Inject
    ConnectorAppResolverBO appResolverBO;

    @Inject
    @RestClient
    GlobalAPIStoreService store;

    @Inject
    WorkflowExecutionBO workflowExecutionBO;

    @Inject
    ExecutionRunMapper mapper;

    @Inject
    ConnectorRunAO connectorRunAO;

    @Inject
    ConnectorTransformerAO transformerAO;

    @Inject
    CohortAO cohortAO;

    @Inject
    FileBO fileBO;

    public ExecutionRunDTO start(ConnectorTransformerDTO app, LinkedHashMap<String, Object> hyperParams, Long connectorRunId,
                                 Long cohortId, String keycloakId) {
        return start(app, hyperParams, null, connectorRunId, cohortId, keycloakId, null);
    }

    public ExecutionRunDTO start(
            ConnectorTransformerDTO app,
            LinkedHashMap<String, Object> hyperParams,
            Map<String, Object> inputData,
            Long connectorRunId,
            Long cohortId,
            String keycloakId,
            Map<String, Long> resolvedInputFileIds
    ) {
        if (app.getAppSlug() != null && !app.getAppSlug().isBlank()) {
            appResolverBO.resolve(app);
        }

        LinkedHashMap<String, Object> inputs = new LinkedHashMap<>();
        classifyInputs(app.getAppVersionId(), inputData, keycloakId, inputs, resolvedInputFileIds);

        String name = app.getMethodName() != null ? app.getMethodName() : app.getAppImage();
        ExecutionRunEntity run = workflowExecutionBO.executeAppTransactional(name, hyperParams, step -> {
            step.setAppImage(app.getAppImage());
            step.setGlobalAppVersionId(app.getAppVersionId());
            if (!inputs.isEmpty()) {
                step.setInputs(inputs);
            }
            if (app.getId() != null) {
                step.setTransformer(transformerAO.findById(app.getId()));
            }
        });
        run.setKeycloakId(keycloakId);
        run.setConnectorRun(connectorRunId != null ? connectorRunAO.findById(connectorRunId) : null);
        run.setCohort(cohortId != null ? cohortAO.findById(cohortId) : null);
        Log.infof("Started app %s as run %d", app.getAppImage(), run.getId());
        return mapper.mapRunEntityToDTO(run, false);
    }

    private void classifyInputs(
            Long appVersionId,
            Map<String, Object> inputData,
            String keycloakId,
            LinkedHashMap<String, Object> inputs,
            Map<String, Long> resolvedInputFileIds
    ) {
        if (inputData == null || inputData.isEmpty()) {
            return;
        }
        List<ToolInputConfigDTO> declaredInputs = null;
        for (Map.Entry<String, Object> entry : inputData.entrySet()) {
            String variable = entry.getKey();
            Object rawValue = entry.getValue();
            if (rawValue == null) {
                continue;
            }
            Long fileId = parseFileId(rawValue);
            if (fileId != null) {
                if (declaredInputs == null) {
                    declaredInputs = loadDeclaredInputs(appVersionId);
                }
                if (isDeclaredScalar(declaredInputs, variable)) {
                    inputs.put(variable, rawValue);
                    continue;
                }
                validateVariableName(variable);
                fileBO.getEntityById(fileId, keycloakId);
                if (resolvedInputFileIds != null) {
                    resolvedInputFileIds.put(variable, fileId);
                }
            } else {
                inputs.put(variable, rawValue);
            }
        }
    }

    private List<ToolInputConfigDTO> loadDeclaredInputs(Long appVersionId) {
        if (appVersionId == null || store == null) {
            return List.of();
        }
        try {
            FederatedAppDetailDTO detail = store.getAppByVersion(appVersionId);
            if (detail != null && detail.getAppConfig() != null && detail.getAppConfig().getInput() != null) {
                return detail.getAppConfig().getInput();
            }
        } catch (Exception e) {
            Log.debugf(e, "Could not load declared inputs for app version %d", appVersionId);
        }
        return List.of();
    }

    private static boolean isDeclaredScalar(List<ToolInputConfigDTO> declaredInputs, String variable) {
        for (ToolInputConfigDTO input : declaredInputs) {
            String key = StringUtils.isNotBlank(input.getVariableName()) ? input.getVariableName() : input.getName();
            if (variable.equals(key)) {
                return input.getType() == ToolConfigDataType.STRING || input.getType() == ToolConfigDataType.TEXT;
            }
        }
        return false;
    }

    private static void validateVariableName(String variable) {
        if (variable == null || variable.isBlank()
                || variable.contains("/") || variable.contains("\\") || variable.contains("..")) {
            throw new BadRequestException("Invalid extractor input variable name: '" + variable + "'");
        }
    }

    private static Long parseFileId(Object raw) {
        if (raw instanceof Number number) {
            long value = number.longValue();
            return value > 0 && number.doubleValue() == (double) value ? value : null;
        }
        if (raw instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.matches("\\d+")) {
                try {
                    long value = Long.parseLong(trimmed);
                    return value > 0 ? value : null;
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }
}
