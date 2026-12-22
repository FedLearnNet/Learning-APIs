package bio.cosy.feddb.local.config;

import bio.cosy.feddb.local.api.cohort.permission.AutoMetricsAccess;
import bio.cosy.feddb.local.api.cohort.permission.AutoStatisticsAccess;
import bio.cosy.feddb.local.api.cohort.permission.AutoTrainingAccess;
import bio.cosy.feddb.local.api.cohort.permission.TrainingAccess;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;
import io.smallrye.config.WithParentName;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
//BFF is here: bio.cosy.feddb.core.security.bff.BffConfig

@ConfigMapping(prefix = "flnet")
public interface FLNetClientConfig {

    GlobalConfig global();

    PrivacyConfig privacy();

    RequestConfig request();

    UserConfig user();

    @WithName("auto-subscribe")
    AutoSubscribe autoSubscribe();

    CalendarConfig calendar();

    ConnectorConfig connector();

    CohortConfig cohort();

    ExecutionConfig execution();

    OrchConfig orch();

    /**
     * Settings for the relay server connection of the controller.
     */
    RelayConfig relay();

    interface OrchConfig {

        @WithName("run-cleanup")
        RunCleanupConfig runCleanup();
    }

    interface RunCleanupConfig {

        @WithDefault("5m")
        String every();
    }

    /**
     * Settings for the relay server connection of the controller.
     */
    interface RelayConfig {

        @WithName("cert-sign")
        CertSignConfig certSign();
    }

    /**
     * Signing of the controller's relay certificate via the global server.
     */
    interface CertSignConfig {

        // how long to wait for the signed certificate before the request is sent again
        @WithDefault("PT5M")
        Duration timeout();

        // how often the request is sent before the step fails
        @WithName("max-attempts")
        @WithDefault("3")
        int maxAttempts();
    }

    interface ExecutionConfig {

        QueueConfig queue();
    }

    /**
     * Training runs, TRE and federated alike, share the resources of the client and start one after another.
     */
    interface QueueConfig {

        @WithDefault("true")
        boolean enabled();

        // runs training at once, the next waits until one ends
        @WithName("max-concurrent")
        @WithDefault("1")
        int maxConcurrent();
    }

    interface CohortConfig {

        @WithName("delete-traceability")
        @WithDefault("true")
        boolean deleteTraceability();

        @WithName("delete-batch-size")
        @WithDefault("100")
        int deleteBatchSize();

        @WithName("cohort-permission")
        DefaultCohortPermission defaultCohortPermission();

        @WithName("deactivate-automatic-cohort-permission")
        DeactivateAutomaticCohortPermission deactivateAutomaticCohortPermission();
    }

    interface ConnectorConfig {

        @WithDefault("Unique Patient ID")
        String externalIdColumn();

        @WithDefault("50")
        int importProgressPublishBatchSize();

        @WithDefault("50000")
        int etlSortChunkSize();

        @WithName("etl-parallelism")
        @WithDefault("10")
        int etlParallelism();

        /**
         * Complete patients sent to an app transformer in one request. Use 1 for legacy tools.
         */
        @WithDefault("100")
        int appTransformBatchPatients();

        /**
         * UTF-8 bytes of the complete START_PREDICTION envelope, including hyperparameters.
         */
        @WithDefault("1048576")
        long appTransformMaxMessageBytes();

        @WithDefault("10")
        int previewRows();

        @WithDefault("ghcr.io/fedlearnnet/python-tool-api/code-transformer-runtime:latest")
        String codeTransformerImage();

        @WithDefault("ghcr.io/fedlearnnet/tool-build-pipeline/pipeline:staging")
        String codeTransformerPipelineImage();

        // importer file rows kept in memory before spilling to an NDJSON disk cache; 0 = disk first
        @WithDefault("0")
        int importRowLimitForDiskCache();

        // tables of a multi-table upload read concurrently; capped by the available cores
        @WithName("import-parse-parallelism")
        @WithDefault("4")
        int importParseParallelism();

        // threads profiling the columns of one table; shared out between concurrently read tables
        @WithName("import-profile-parallelism")
        @WithDefault("4")
        int importProfileParallelism();

        // base dir for ETL temp files; unset = JVM temp dir
        @WithName("etl-work-directory")
        Optional<String> etlWorkDirectory();

    }


    interface DeactivateAutomaticCohortPermission {

        @WithDefault("false")
        boolean statistics();

        @WithDefault("false")
        boolean metrics();

        @WithDefault("false")
        boolean learning();
    }

    interface DefaultCohortPermission {

        @WithName("enabled")
        @WithDefault("true")
        boolean enabled();

        @WithName("query-retry-time")
        @WithDefault("3")
        Integer queryRetryTime();

        @WithName("is-allowed-to-query")
        @WithDefault("true")
        Boolean isAllowedToQuery();

        @WithName("query-sample-threshold")
        @WithDefault("100")
        Integer querySampleThreshold();

        @WithName("global-user-id")
        Optional<String> globalUserId();

        @WithName("federated-training-access")
        @WithDefault("ENABLED")
        TrainingAccess federatedTrainingAccess();

        @WithName("auto-training-access")
        @WithDefault("ALL")
        AutoTrainingAccess autoTrainingAccess();

        @WithName("tre-training-access")
        @WithDefault("ENABLED")
        TrainingAccess treTrainingAccess();

        @WithName("tre-auto-training-access")
        @WithDefault("ALL")
        AutoTrainingAccess treAutoTrainingAccess();

        @WithName("auto-statistics-access")
        @WithDefault("ALL")
        AutoStatisticsAccess autoStatisticsAccess();

        @WithName("auto-metrics-access")
        @WithDefault("ALL")
        AutoMetricsAccess autoMetricsAccess();
    }

    interface AutoSubscribe {
        @WithParentName
        Map<String, AutoSubscribeGroupConfig> groups();

        @WithName("enabled")
        @WithDefault("false")
        Boolean enabled();

        @WithName("platform-wait-timeout")
        @WithDefault("PT30M")
        Duration platformWaitTimeout();

        @WithName("platform-poll-interval")
        @WithDefault("PT10S")
        Duration platformPollInterval();
    }

    interface AutoSubscribeGroupConfig {

        @WithName("global-schema-id")
        String globalSchemaId();

        @WithName("cohort-name")
        String cohortName();

        @WithName("etl-data-path")
        Optional<String> etlDataPath();

        @WithName("connector-path")
        Optional<String> connectorPath();

        @WithName("add-for-user")
        Optional<String> addForUser();

        @WithName("use-default-cohort-permission")
        @WithDefault("true")
        Boolean useDefaultCohortPermission();

        @WithName("cohort-permission")
        DefaultCohortPermission defaultCohortPermission();

        @WithName("enabled-file-watching")
        @WithDefault("false")
        Boolean fileWatching();
    }


    interface PrivacyConfig {

        QueryPrivacyConfig query();

        StatisticsPrivacyConfig statistics();
    }

    interface QueryPrivacyConfig {

        @WithName("min-count")
        @WithDefault("100")
        int minCount();

        @WithName("max-conditions")
        @WithDefault("30")
        int maxConditions();

        @WithName("max-temporal-relations")
        @WithDefault("5")
        int maxTemporalRelations();

        @WithName("max-depth")
        @WithDefault("6")
        int maxDepth();
    }

    interface StatisticsPrivacyConfig {

        @WithDefault("true")
        boolean enabled();

        @WithName("min-subjects")
        @WithDefault("10")
        int minSubjects();

        @WithName("count-rounding-base")
        @WithDefault("5")
        int countRoundingBase();

        @WithName("unique-rounding-base")
        @WithDefault("5")
        int uniqueRoundingBase();

        @WithName("min-category-count")
        @WithDefault("3")
        int minCategoryCount();

        @WithName("numeric-decimals")
        @WithDefault("1")
        int numericDecimals();

        @WithName("remove-extreme-values")
        @WithDefault("true")
        boolean removeExtremeValues();

        @WithName("keep-local-ids")
        @WithDefault("false")
        boolean keepLocalIds();
    }


    interface RequestConfig {

        DataStatisticsConfig dataStatistics();

        RunMetricsConfig runMetrics();
    }

    interface DataStatisticsConfig {

        @WithDefault("true")
        boolean enabled();

        @WithDefault("false")
        boolean returnAllOnEmpty();
    }

    interface RunMetricsConfig {

        @WithDefault("true")
        boolean enabled();
    }

    interface UserConfig {

        @WithDefault("SYSTEM")
        String systemUserName();
    }

    interface CalendarConfig {

        GregorianConfig gregorian();
    }

    interface GregorianConfig {

        @WithDefault("pragmatic")
        String adoption();
    }

    interface GlobalConfig {

        SocketConfig socket();

        AuthConfig auth();
    }

    interface AuthConfig {

        Optional<String> username();

        Optional<String> password();

        @WithName("authorization-header")
        Optional<String> authorizationHeader();
    }

    interface SocketConfig {

        @WithName("enabled")
        @WithDefault("true")
        Boolean enabled();

        URI uri();

        ReconnectConfig reconnect();
    }

    interface ReconnectConfig {

        @WithDefault("5")
        int attempts();

        DelayConfig delay();
    }

    interface DelayConfig {

        @WithDefault("1000")
        int init();

        @WithDefault("30000")
        int reconnect();
    }
}
