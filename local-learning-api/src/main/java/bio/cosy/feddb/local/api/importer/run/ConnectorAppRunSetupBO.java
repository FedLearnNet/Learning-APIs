package bio.cosy.feddb.local.api.importer.run;

import bio.cosy.feddb.core.api.app.config.ToolConfigDataType;
import bio.cosy.feddb.local.api.cohort.CohortAO;
import bio.cosy.feddb.local.api.file.FileBO;
import bio.cosy.feddb.local.api.file.FileEntity;
import bio.cosy.feddb.local.api.importer.extract.ConnectorAppResolverBO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerAO;
import bio.cosy.feddb.local.api.importer.transformer.ConnectorTransformerDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunDTO;
import bio.cosy.feddb.local.execution.run.ExecutionRunEntity;
import bio.cosy.feddb.local.execution.run.ExecutionRunMapper;
import bio.cosy.feddb.local.execution.run.WorkflowExecutionBO;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

@ApplicationScoped
public class ConnectorAppRunSetupBO {

    @Inject
    ConnectorAppResolverBO appResolverBO;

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

    /** Result of starting an app run: the run DTO plus any resolved general FileEntity IDs to link on attempt launch. */
    public record StartedAppRun(ExecutionRunDTO run, LinkedHashMap<String, Long> inputFileIds) {
    }

    public ExecutionRunDTO start(ConnectorTransformerDTO app, LinkedHashMap<String, Object> hyperParams, Long connectorRunId,
                                 Long cohortId, String keycloakId) {
        return startWithInputs(app, hyperParams, null, connectorRunId, cohortId, keycloakId).run();
    }

    public StartedAppRun startWithInputs(
            ConnectorTransformerDTO app,
            LinkedHashMap<String, Object> hyperParams,
            Map<String, Object> inputData,
            Long connectorRunId,
            Long cohortId,
            String keycloakId
    ) {
        if (app.getAppSlug() != null && !app.getAppSlug().isBlank()) {
            appResolverBO.resolve(app);
        }

        LinkedHashMap<String, Object> scalarInputs = new LinkedHashMap<>();
        LinkedHashMap<String, String> inputFilePaths = new LinkedHashMap<>();
        LinkedHashMap<String, Long> inputFileIds = new LinkedHashMap<>();
        classifyInputs(app.getAppVersionId(), inputData, keycloakId, scalarInputs, inputFilePaths, inputFileIds);

        String name = app.getMethodName() != null ? app.getMethodName() : app.getAppImage();
        ExecutionRunEntity run = workflowExecutionBO.executeAppTransactional(name, hyperParams, step -> {
            step.setAppImage(app.getAppImage());
            step.setGlobalAppVersionId(app.getAppVersionId());
            if (!scalarInputs.isEmpty()) {
                step.setInputs(scalarInputs);
            }
            if (!inputFilePaths.isEmpty()) {
                step.setInputFilePaths(inputFilePaths);
            }
            if (app.getId() != null) {
                step.setTransformer(transformerAO.findById(app.getId()));
            }
        });
        run.setKeycloakId(keycloakId);
        run.setConnectorRun(connectorRunId != null ? connectorRunAO.findById(connectorRunId) : null);
        run.setCohort(cohortId != null ? cohortAO.findById(cohortId) : null);
        Log.infof("Started app %s as run %d", app.getAppImage(), run.getId());
        return new StartedAppRun(mapper.mapRunEntityToDTO(run, false), inputFileIds);
    }

    private void classifyInputs(
            Long appVersionId,
            Map<String, Object> inputData,
            String keycloakId,
            LinkedHashMap<String, Object> scalarInputs,
            LinkedHashMap<String, String> inputFilePaths,
            LinkedHashMap<String, Long> inputFileIds
    ) {
        if (inputData == null || inputData.isEmpty()) {
            return;
        }
        Map<String, ToolConfigDataType> declaredTypes = null;
        for (Map.Entry<String, Object> entry : inputData.entrySet()) {
            String variable = entry.getKey();
            Object rawValue = entry.getValue();
            if (rawValue == null) {
                continue;
            }
            Long fileId = parseFileId(rawValue);
            if (fileId != null) {
                if (declaredTypes == null) {
                    declaredTypes = appResolverBO != null
                            ? appResolverBO.resolveInputTypes(appVersionId)
                            : Map.of();
                }
                ToolConfigDataType declaredType = declaredTypes.get(variable);
                if (declaredType == ToolConfigDataType.STRING || declaredType == ToolConfigDataType.TEXT) {
                    scalarInputs.put(variable, rawValue);
                    continue;
                }
                validateVariableName(variable);
                FileEntity file = fileBO.getEntityById(fileId, keycloakId);
                inputFileIds.put(variable, fileId);
                inputFilePaths.put(variable, volumeFileName(variable, file.getFileName()));
            } else {
                scalarInputs.put(variable, rawValue);
            }
        }
    }

    /** Matches {@link bio.cosy.feddb.core.execution.file.BaseExecutionFileDTO#getFileNameWithExtension()}. */
    static String volumeFileName(String variable, String originalFileName) {
        String extension = FilenameUtils.getExtension(originalFileName);
        if (StringUtils.isEmpty(extension)) {
            return variable;
        }
        if (!extension.matches("[a-zA-Z0-9_-]+")) {
            throw new BadRequestException("Unsafe file extension for input '" + variable + "'");
        }
        return variable + "." + extension;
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
