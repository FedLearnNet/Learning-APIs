package de.unihamburg.daibetes.config;

import bio.cosy.feddb.core.autoimport.FLNetConfigPaths;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

//Intended for all custom properties with a "flnet" prefix
//BFF is here: bio.cosy.feddb.core.security.bff.BffConfig
@ConfigMapping(prefix = "flnet")
public interface FLNetConfig {

    GuardTrailsConfig guardtrails();

    ToolsConfig tools();

    @WithName("tool-configs")
    FLNetConfigPaths toolConfigs();

    @WithName("tool-imports")
    ToolImportConfig toolImports();

    @WithName("workflow-imports")
    ToolImportConfig workflowImports();

    // Tool, workflow and store imports run after startup instead of delaying it
    @WithName("startup.background-imports")
    @WithDefault("true")
    boolean backgroundStartupImports();

    @WithName("create-vector-extension-on-startup")
    @WithDefault("true")
    boolean createVectorExtensionOnStartup();

    Ingestor ingestor();

    @WithName("federated-learning")
    FederatedLearningConfig federatedLearning();

    QueryConfig query();

    @WithName("pipeline.builder.image")
    Optional<String> pipelineBuilderImage();

    @WithName("pipeline.rescan.cron")
    String pipelineRescanCron();

    @WithName("audit.min-acceptance-amount")
    @WithDefault("1")
    Long auditMinAcceptanceAmount();

    @WithName("llm-audit")
    LlmAuditConfig llmAudit();

    DataAnalysisConfig dataAnalysis();

    @WithName("test-engine")
    TestEngineConfig testEngine();

    interface TestEngineConfig {
        // A container that neither connected nor, as a self-test, exited by then fails
        @WithDefault("10M")
        Duration startTimeout();

        FederatedTestConfig federated();
    }

    interface FederatedTestConfig {
        // Federated test runs use the platform's relay and controller instead of simulating them in the engine
        @WithDefault("true")
        boolean useDockerizedController();

        @WithDefault("http://relay:9140/")
        String relayUrl();

        @WithDefault("http://controller:8000/")
        String controllerOrchUrl();

        @WithDefault("http://controller:8001/")
        String controllerCommUrl();
    }

    OrchConfig orch();

    interface OrchConfig {

        @WithName("run-cleanup")
        RunCleanupConfig runCleanup();
    }

    interface RunCleanupConfig {

        @WithDefault("5m")
        String every();
    }

    RuntimeConfig runtime();

    interface RuntimeConfig {
        // Shows the platform's own share of a run's time next to the app's.
        @WithName("overhead.enabled")
        @WithDefault("false")
        boolean overheadEnabled();
    }

    interface LlmAuditConfig {

        @WithDefault("true")
        boolean enabled();

        // Requests per user within 24 hours, admins are exempt
        @WithDefault("3")
        int perUserPerDay();

        // Audits running against the LLM at the same time
        @WithDefault("1")
        int parallelism();

        // Pending and running audits platform-wide, further requests are rejected
        @WithDefault("10")
        int maxQueued();

        // Characters of source code put into the prompt
        @WithDefault("120000")
        int sourceCharBudget();

        // Characters of a single file before it gets truncated
        @WithDefault("30000")
        int maxFileChars();

        @WithDefault("50")
        int maxSastFindings();

        @WithDefault("40")
        int maxVulnerabilities();

        @WithDefault("31457280")
        long maxArchiveBytes();

        @WithDefault("1048576")
        long maxFileBytes();
    }

    interface DataAnalysisConfig {

        // Timeout for the app to connect to the platform
        @WithDefault("10M")
        Duration inactivityTimeout();
    }

    interface GuardTrailsConfig {
        PromptInjectionConfig promptInjection();

        GroundingConfig grounding();
    }

    interface GroundingConfig {
        ScoreConfig score();

        @WithDefault("true")
        boolean enabled();
    }

    interface PromptInjectionConfig {
        ScoreConfig score();

        @WithDefault("true")
        boolean enabled();

        AgentConfig agent();
    }

    interface ScoreConfig {
        @WithDefault("0.7")
        double threshold();
    }

    interface AgentConfig {
        @WithDefault("true")
        boolean enabled();
    }

    interface ToolsConfig {

        SemanticScholarConfig semanticScholar();
    }

    interface SemanticScholarConfig {
        Optional<String> apiKey();

        @WithDefault("100")
        int limit();
    }


    interface ToolImportConfig extends FLNetConfigPaths {

        @WithDefault("admin")
        String owner();

        @WithDefault("false")
        boolean createUnpublishedVersion();

        @WithDefault("true")
        boolean overrideExisting();

        @WithDefault("IF_NOT_EXISTS_IN_REGISTRY")
        ToolImportBuildingOnStart buildOnImport();

        @WithDefault("true")
        @WithName("remove-image-on-build-failure")
        boolean removeImageOnBuildFailure();

        // Only tools with these names or slugs are built on import, all others are imported without a build
        @WithName("build-only")
        Optional<List<String>> buildOnly();

        // Imported tool builds running at the same time
        @WithDefault("3")
        @WithName("build-parallelism")
        int buildParallelism();

        // Writes the build information of a successful import build back into the tool JSON
        @WithDefault("false")
        @WithName("replace-build-info")
        boolean replaceBuildInfo();

    }

    interface Ingestor {

        @WithDefault("true")
        boolean enableStartUp();

        @WithDefault("false")
        boolean ignoreStartUpCheck();

    }

    interface QueryConfig {

        // non TRE clients with matches needed before a result shows
        @WithDefault("3")
        @WithName("min-query-results")
        int minQueryResults();

        // the result shows once all clients answered, at the latest after this; later answers are rejected
        @WithDefault("PT5M")
        @WithName("release-timeout")
        Duration releaseTimeout();
    }

    interface FederatedLearningConfig {

        @WithDefault("3")
        @WithName("participants.minamount")
        int participantsMinAmount();

        @WithDefault("100")
        @WithName("participants.mindatacount")
        int participantsMinDataCount();

        @WithDefault("false")
        @WithName("platform-aggregator.enabled")
        boolean platformAggregatorEnabled();

        FlowerConfig flower();
    }

    interface FlowerConfig {

        // The platform's own externally-reachable SuperLink address (host:port) - what a clinic's
        // SuperNode connects to for a Flower-tagged step. Empty until the team sets up that
        // exposure (see Flower_Integration_Plan.md); a Flower step then fails its relay setup with
        // a clear error instead of silently sending clinics no address at all.
        Optional<String> superlinkAddress();

        // The host port orch-api publishes the platform aggregator's SuperLink on. Defaults to
        // the port of superlinkAddress; set it when clinics reach the platform through a proxy
        // or NAT that maps a different port.
        Optional<Integer> superlinkHostPort();

        // A training with a Flower step that runs longer than this fails, so one whose clinics or aggregator hang
        // ends. Federated learning can take long, so it is generous.
        @WithDefault("P7D")
        Duration maxRunDuration();

        // How often running trainings with a Flower step are checked against maxRunDuration.
        @WithDefault("10m")
        String maxRunDurationCheckEvery();
    }


    ObserverConfig observer();

    interface ObserverConfig {
        @WithDefault("false")
        boolean enabled();
    }
}
