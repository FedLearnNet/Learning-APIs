package bio.cosy.feddb.local.api.cohort;

import bio.cosy.feddb.core.helper.FileHelper;
import bio.cosy.feddb.core.helper.ResourceLoader;
import bio.cosy.feddb.local.api.cohort.permission.PermissionBO;
import bio.cosy.feddb.local.api.cohort.permission.PermissionDTO;
import bio.cosy.feddb.local.api.importer.ImporterDataFileWatcherBO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorBO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import bio.cosy.feddb.local.api.importer.connector.input.FileUploadSettingsDTO;
import bio.cosy.feddb.local.api.importer.files.ConnectorFilesDTO;
import bio.cosy.feddb.local.api.importer.files.upload.ConnectorFileUploadBO;
import bio.cosy.feddb.local.api.importer.run.ConnectorRunBO;
import bio.cosy.feddb.local.config.FLNetClientConfig;
import io.quarkus.logging.Log;
import io.quarkus.narayana.jta.runtime.TransactionConfiguration;
import io.quarkus.oidc.client.OidcClientException;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.scheduler.Scheduler;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class AutoSubscriberBO {

    // When the platform and the client start together the global schema may only appear after a
    // while, so groups whose schema is not available yet are retried on a timer.
    private static final int SCHEMA_RETRY_MAX_ATTEMPTS = 20;
    private static final int SCHEMA_RETRY_INTERVAL_SECONDS = 15;
    private static final String SCHEMA_RETRY_JOB = "auto-subscribe-schema-retry";
    private final Map<String, PendingGroup> pendingGroups = new ConcurrentHashMap<>();
    @Inject
    Scheduler scheduler;
    @Inject
    CohortBO cohortBO;
    @Inject
    CohortAO cohortAO;
    @Inject
    PermissionBO permissionBO;
    @Inject
    ConnectorBO connectorBO;
    @Inject
    ConnectorRunBO connectorRunBO;
    @Inject
    ImporterDataFileWatcherBO etlDataFileWatcherBO;
    @Inject
    ConnectorFileUploadBO uploadBO;
    @Inject
    FLNetClientConfig config;

    /**
     * The global platform answers 404 until the schema exists, and is unreachable or answers 5xx
     * while it is still starting; its Keycloak may not accept the global login yet either
     * (OidcClientException). Anything else is a real failure and is not retried.
     */
    private static boolean isSchemaNotYetAvailable(Throwable throwable) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (t instanceof NotFoundException || t instanceof ProcessingException
                    || t instanceof OidcClientException || t instanceof ConnectException) {
                return true;
            }
            if (t instanceof WebApplicationException wae && wae.getResponse() != null
                    && wae.getResponse().getStatus() >= 500) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    public Uni<Boolean> subscribeToFLNet(Map<String, FLNetClientConfig.AutoSubscribeGroupConfig> groups) {
        if (groups == null || groups.isEmpty()) {
            Log.info("AutoSubscribe: no groups configured, nothing to do");
            return Uni.createFrom().item(true);
        }
        // The groups run one after another on a single worker thread, so the main
        // startup thread is not blocked but the subscriptions do not race each other.
        //
        // Subscribing resolves the schema's ontologies and datatypes through a
        // check-then-insert (see OntologyBO#fetchOrCreate). Two groups typically share
        // most of those — in the reference deployment the US-130 and the MIMIC-IV
        // schema are the same fifty variables — so running them concurrently makes two
        // transactions insert the same ontology.global_id and deadlock in PostgreSQL,
        // failing whichever group loses the race. Sequential subscription lets the
        // second group find what the first one created.
        //
        // Groups whose schema is not available on the global platform yet are retried by a
        // scheduled job, which is only registered after this pass so that it keeps the
        // subscriptions sequential as well. The returned Uni completes after the first pass.
        return Uni.createFrom().emitter(emitter ->
                Infrastructure.getDefaultExecutor().execute(() -> {
                    boolean allSucceeded = true;
                    for (Map.Entry<String, FLNetClientConfig.AutoSubscribeGroupConfig> entry : groups.entrySet()) {
                        try {
                            allSucceeded &= runSubscribe(entry.getKey(), entry.getValue());
                        } catch (Throwable throwable) {
                            if (throwable instanceof SchemaNotAvailableException) {
                                Log.warnf("AutoSubscribe '%s': %s, retrying every %ds (max %d attempts)",
                                        entry.getKey(), throwable.getMessage(),
                                        SCHEMA_RETRY_INTERVAL_SECONDS, SCHEMA_RETRY_MAX_ATTEMPTS);
                                pendingGroups.put(entry.getKey(), new PendingGroup(entry.getValue(), 0));
                            } else {
                                Log.errorf(throwable, "AutoSubscribe '%s' failed: %s", entry.getKey(), throwable.getMessage());
                            }
                            allSucceeded = false;
                        }
                    }
                    if (!pendingGroups.isEmpty()) {
                        scheduleSchemaRetry();
                    }
                    emitter.complete(allSucceeded);
                }));
    }

    public Uni<Boolean> subscribeToFLNet(String name, FLNetClientConfig.AutoSubscribeGroupConfig groupConfig) {
        return Uni.createFrom().emitter(emitter ->
                Infrastructure.getDefaultExecutor().execute(() -> {
                    try {
                        emitter.complete(runSubscribe(name, groupConfig));
                    } catch (Throwable throwable) {
                        Log.errorf(throwable, "AutoSubscribe '%s' failed: %s", name, throwable.getMessage());
                        emitter.complete(false);
                    }
                }));
    }

    private synchronized void scheduleSchemaRetry() {
        if (scheduler.getScheduledJob(SCHEMA_RETRY_JOB) != null) {
            return;
        }
        scheduler.newJob(SCHEMA_RETRY_JOB)
                .setInterval(SCHEMA_RETRY_INTERVAL_SECONDS + "s")
                .setDelayed(SCHEMA_RETRY_INTERVAL_SECONDS + "s")
                .setConcurrentExecution(Scheduled.ConcurrentExecution.SKIP)
                .setTask(executionContext -> retryPendingGroups())
                .schedule();
    }

    /**
     * Retries the pending groups one after another; SKIP on the job keeps ticks from overlapping.
     */
    void retryPendingGroups() {
        for (Map.Entry<String, PendingGroup> entry : Map.copyOf(pendingGroups).entrySet()) {
            String name = entry.getKey();
            PendingGroup pending = entry.getValue();
            int attempt = pending.attempts() + 1;
            try {
                runSubscribe(name, pending.config());
                pendingGroups.remove(name);
            } catch (Throwable throwable) {
                if (!(throwable instanceof SchemaNotAvailableException)) {
                    Log.errorf("AutoSubscribe '%s' failed: %s", name, throwable.getMessage(), throwable);
                    pendingGroups.remove(name);
                } else if (attempt >= SCHEMA_RETRY_MAX_ATTEMPTS) {
                    Log.errorf("AutoSubscribe '%s': schema %s still not available after %d retries, giving up",
                            name, pending.config().globalSchemaId(), attempt);
                    pendingGroups.remove(name);
                } else {
                    Log.infof("AutoSubscribe '%s': schema %s not available yet, retry %d/%d",
                            name, pending.config().globalSchemaId(), attempt, SCHEMA_RETRY_MAX_ATTEMPTS);
                    pendingGroups.put(name, new PendingGroup(pending.config(), attempt));
                }
            }
        }
        unscheduleSchemaRetryIfDone();
    }

    private synchronized void unscheduleSchemaRetryIfDone() {
        if (pendingGroups.isEmpty()) {
            scheduler.unscheduleJob(SCHEMA_RETRY_JOB);
            Log.info("AutoSubscribe: no groups left waiting for their schema, stopped retrying");
        }
    }

    @ActivateRequestContext
    public boolean runSubscribe(String name, FLNetClientConfig.AutoSubscribeGroupConfig groupConfig) {
        Log.infof("AutoSubscribe '%s': starting", name);
        String keycloakId = groupConfig.addForUser().orElseGet(() -> config.user().systemUserName());
        ConnectorDTO connector = prepareSubscription(name, groupConfig, keycloakId);

        if (connector != null) {
            startConnectorRunAndWatch(name, groupConfig, connector, keycloakId);
        }

        Log.infof("AutoSubscribe '%s': done", name);
        return true;
    }

    public ConnectorDTO prepareSubscription(String name,
                                            FLNetClientConfig.AutoSubscribeGroupConfig groupConfig,
                                            String keycloakId) {
        Long cohortId;
        try {
            cohortId = ensureCohort(name, groupConfig, keycloakId);
        } catch (RuntimeException e) {
            if (isSchemaNotYetAvailable(e)) {
                throw new SchemaNotAvailableException(groupConfig.globalSchemaId(), e);
            }
            throw e;
        }

        return groupConfig.connectorPath()
                .map(connectorPath -> ensureConnector(name, groupConfig, cohortId, connectorPath, keycloakId))
                .orElse(null);
    }

    private void startConnectorRunAndWatch(String name,
                                           FLNetClientConfig.AutoSubscribeGroupConfig groupConfig,
                                           ConnectorDTO connector,
                                           String keycloakId) {
        if (Boolean.TRUE.equals(groupConfig.fileWatching())) {
            groupConfig.etlDataPath().ifPresent(
                    etlDataPath -> etlDataFileWatcherBO.watch(name, etlDataPath, connector.getId(), keycloakId));
        }

        if (!hasRunnableInput(connector)) {
            Log.warnf(
                    "AutoSubscribe '%s': skipping run for connector %d because no input file is attached",
                    name, connector.getId());
            return;
        }

        Log.infof("AutoSubscribe '%s': starting run for connector %d", name, connector.getId());
        connectorRunBO.startRun(connector.getId(), true, false, keycloakId);
    }

    private boolean hasRunnableInput(ConnectorDTO connector) {
        if (connector.getInputConfig() instanceof FileUploadSettingsDTO fileSettings) {
            return fileSettings.getFileId() != null;
        }
        return true;
    }

    @Transactional
    public Long ensureCohort(String name,
                             FLNetClientConfig.AutoSubscribeGroupConfig groupConfig,
                             String keycloakId) {
        Long cohortId;
        Optional<CohortEntity> existingCohort = cohortAO.findByName(groupConfig.cohortName());
        if (existingCohort.isPresent()) {
            // Cohort already exists — skip subscribe / cohort creation / permission setup
            // (steps 1–4).
            cohortId = existingCohort.get().getId();
            Log.infof("AutoSubscribe '%s': cohort '%s' (id=%d) already exists, skipping schema subscribe and permission setup",
                    name, groupConfig.cohortName(), cohortId);
        } else {
            // Subscribe to the global schema by id and create the cohort named after the
            // schema.
            CreateCohortDTO createDTO = new CreateCohortDTO();
            createDTO.setName(groupConfig.cohortName());
            createDTO.setGlobalSchemaID(groupConfig.globalSchemaId());
            CohortDTO cohort = cohortBO.create(createDTO, keycloakId, false);
            cohortId = cohort.getId();
            Log.infof("AutoSubscribe '%s': cohort %d created", name, cohortId);

            // Apply permission directly from configuration (with the configured defaults).
            PermissionDTO permission = new PermissionDTO();
            permission.setCohortId(cohortId);
            if (groupConfig.useDefaultCohortPermission()) {
                permissionBO.setDefault(permission, config.cohort().defaultCohortPermission());
            } else {
                permissionBO.setDefault(permission, groupConfig.defaultCohortPermission());
            }
            permissionBO.create(permission);
            Log.infof("AutoSubscribe '%s': permission applied to cohort %d", name, cohortId);
        }
        return cohortId;
    }

    /**
     * Creating the connector also uploads the configured ETL file into a PostgreSQL
     * large object, which happens inside this transaction. Real source archives are
     * large — full MIMIC-IV is several gigabytes — and streaming one into the database
     * takes far longer than the default 60-second transaction timeout, after which the
     * reaper aborts the transaction mid-write and the subscription fails.
     * <p>
     * The upload is only part of it: the same call parses every ZIP entry to a disk-backed
     * table and profiles all of their rows, which on full MIMIC-IV overran even an hour.
     * The work is bounded by file size rather than by lock contention - nothing else waits
     * on these rows - so the budget is deliberately far above the observed runtime.
     */
    @Transactional
    @TransactionConfiguration(timeout = 14_400)
    public ConnectorDTO ensureConnector(String name,
                                        FLNetClientConfig.AutoSubscribeGroupConfig groupConfig,
                                        Long cohortId,
                                        String connectorPath,
                                        String keycloakId) {
        ConnectorDTO connector = connectorBO.getAllByCohortIdAndName(cohortId, name)
                .orElseGet(() -> connectorBO.getAllByCohortId(cohortId, keycloakId).stream().findFirst().orElse(null));
        if (connector != null) {
            Log.infof("AutoSubscribe '%s': reusing existing connector %d for cohort %d", name, connector.getId(),
                    cohortId);
        } else {
            connector = createConnector(name, cohortId, connectorPath, keycloakId);
        }
        if (connector == null) {
            throw new IllegalStateException("AutoSubscribe '" + name + "': connector import returned no connector");
        }
        attachConfiguredFile(name, groupConfig, cohortId, connector, keycloakId);
        Log.infof("AutoSubscribe '%s': using connector %d (%d steps) for cohort %d ", name, connector.getId(),
                connector.getTransformer() == null ? 0 : connector.getTransformer().size(), cohortId);
        return connector;
    }

    private ConnectorDTO createConnector(String name,
                                         Long cohortId,
                                         String connectorPath,
                                         String keycloakId) {
        Log.infof("AutoSubscribe '%s': loading connector from %s", name, connectorPath);
        return connectorBO.importFromRemoteUrl(connectorPath, cohortId, keycloakId, name);
    }

    private void attachConfiguredFile(String name,
                                      FLNetClientConfig.AutoSubscribeGroupConfig groupConfig,
                                      Long cohortId,
                                      ConnectorDTO connector,
                                      String keycloakId) {
        if (connector.getInputConfig() instanceof FileUploadSettingsDTO settings && settings.getFileId() != null) {
            return;
        }
        groupConfig.etlDataPath().ifPresent(etlDataPath -> {
            if (etlDataPath.isBlank()) {
                return;
            }
            if (!(connector.getInputConfig() instanceof FileUploadSettingsDTO fileSettings)) {
                Log.warnf("AutoSubscribe '%s': connector input is not a file upload, cannot attach %s",
                        name, etlDataPath);
                return;
            }
            File etlFile;
            try {
                etlFile = ResourceLoader.loadAsFile(etlDataPath);
            } catch (IOException e) {
                throw new IllegalStateException("AutoSubscribe '" + name + "': failed to load etl-data-path " + etlDataPath, e);
            }
            if (!etlFile.exists()) {
                throw new IllegalStateException("AutoSubscribe '" + name + "': etl-data-path does not exist: " + etlDataPath);
            }
            ConnectorFilesDTO uploaded = uploadBO.uploadFileForCohort(
                    cohortId,
                    etlFile,
                    FileHelper.fileName(Path.of(etlDataPath)),
                    config.user().systemUserName(),
                    fileSettings.toFileParsingSettings()
            );
            fileSettings.setFileId(uploaded.getId());
            connectorBO.update(connector.getId(), connector, keycloakId);
            Log.infof("AutoSubscribe '%s': attached file %d to connector %d",
                    name, uploaded.getId(), connector.getId());
        });
    }

    private record PendingGroup(FLNetClientConfig.AutoSubscribeGroupConfig config, int attempts) {
    }

    /**
     * Subscribing to the global schema failed because it does not exist (yet) or the global
     * platform is not reachable; the group is worth retrying.
     */
    public static class SchemaNotAvailableException extends RuntimeException {
        SchemaNotAvailableException(String globalSchemaId, Throwable cause) {
            super("Schema " + globalSchemaId + " not available: " + cause.getMessage(), cause);
        }
    }
}
