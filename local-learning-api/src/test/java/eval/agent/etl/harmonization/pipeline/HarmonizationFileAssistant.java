package eval.agent.etl.harmonization.pipeline;

import bio.cosy.feddb.core.api.file.analytics.ColumnProfile;
import bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageDTO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationAssistantBO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationBO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationDTO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationFileBO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationResultDTO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationRunBO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationTargetBO;
import bio.cosy.feddb.local.api.harmonization.HarmonizationTargetDTO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import bio.cosy.feddb.local.config.FLNetClientConfig;
import eval.agent.etl.pipeline.AcetlAssistant;
import eval.agent.etl.pojo.AcetlDataset;
import eval.agent.etl.setting.AcetlDatasets;
import eval.agent.etl.pipeline.AcetlEffortTracker;
import eval.agent.etl.pipeline.AcetlProgress;
import eval.agent.etl.score.AcetlScoring;
import eval.agent.etl.pojo.AcetlSuggestion;
import eval.agent.etl.pipeline.ModelCallCounter;
import io.quarkus.narayana.jta.runtime.TransactionConfiguration;
import io.smallrye.mutiny.subscription.Cancellable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageType.APPLY;

/**
 * Runs the agent on a file harmonization like a user of the frontend: the reference file gives the target columns,
 * the agent maps the source file onto them, the harmonization is saved, which combines equal steps, and run.
 */
@ApplicationScoped
public class HarmonizationFileAssistant {

    private static final long TIMEOUT_HOURS = 6;

    @Inject
    HarmonizationFileBO fileBO;

    @Inject
    HarmonizationBO harmonizationBO;

    @Inject
    HarmonizationRunBO runBO;

    @Inject
    HarmonizationTargetBO targetBO;

    @Inject
    HarmonizationAssistantBO assistantBO;

    @Inject
    FLNetClientConfig config;

    @Inject
    ModelCallCounter calls;

    @Transactional
    public Long uploadTransactional(String path) {
        File file = AcetlScoring.resource(path);
        return fileBO.upload(file, Path.of(path).getFileName().toString(), keycloakId()).getId();
    }

    @Transactional
    public List<HarmonizationTargetDTO> targetsTransactional(Long referenceId) {
        return targetBO.targets(referenceId, AcetlDatasets.HARMONIZATION_KEY, keycloakId());
    }

    @Transactional
    public HarmonizationDTO createTransactional(AcetlDataset dataset, Long referenceId, List<HarmonizationTargetDTO> targets,
                                                Long sourceId) {
        HarmonizationDTO harmonization = new HarmonizationDTO();
        harmonization.setName(dataset.getName());
        harmonization.setReferenceFileId(referenceId);
        harmonization.setReferenceKey(AcetlDatasets.HARMONIZATION_KEY);
        harmonization.setTargets(targets);
        harmonization.setSourceFileId(sourceId);
        harmonization.setSourceKey(dataset.getIdColumn());
        harmonization.setSourceMergeConfig(dataset.getMerge());
        return harmonizationBO.create(harmonization, keycloakId());
    }

    @Transactional
    public Map<String, ColumnProfile> sourceColumnsTransactional(Long sourceId) {
        return fileBO.profilesByName(sourceId, keycloakId());
    }

    /** Saves the connector of the agent into the harmonization. */
    @Transactional
    public HarmonizationDTO saveTransactional(HarmonizationDTO harmonization, ConnectorDTO connector) {
        harmonization.setTransformer(connector.getTransformer());
        harmonization.setMapping(connector.getSchemaMapping());
        return harmonizationBO.update(harmonization.getId(), harmonization, keycloakId());
    }

    @Transactional
    @TransactionConfiguration(timeout = 3600)
    public HarmonizationResultDTO runTransactional(HarmonizationDTO harmonization) {
        return runBO.run(harmonization, keycloakId());
    }

    @Transactional
    public File outputTransactional(HarmonizationResultDTO result) {
        return fileBO.loadFile(result.getOutputFileId(), keycloakId()).file();
    }

    public AcetlSuggestion suggest(HarmonizationDTO harmonization, Map<String, ColumnProfile> sourceColumns,
                                   AcetlProgress progress) {
        Long id = harmonization.getId();
        List<TransformerAssistantMessageDTO> nodes = new CopyOnWriteArrayList<>();
        CompletableFuture<ConnectorDTO> applied = new CompletableFuture<>();
        AcetlEffortTracker effort = new AcetlEffortTracker(calls);
        assistantBO.start(harmonization, sourceColumns, keycloakId());
        Cancellable events = assistantBO.events(id).subscribe().with(message -> {
            effort.accept(message);
            progress.accept(message);
            switch (message.getType()) {
                case CHAT_MESSAGE -> AcetlAssistant.answer(message.getChatMessage(), harmonization.getSourceKey())
                        .ifPresent(answer -> assistantBO.message(id, answer));
                case NODE_RESULT -> AcetlAssistant.addNode(nodes, message);
                case DONE -> assistantBO.message(id, apply(nodes));
                case APPLIED -> applied.complete(message.getConnector());
                case ERROR -> applied.completeExceptionally(new IllegalStateException(message.getMessage()));
                default -> {
                }
            }
        }, applied::completeExceptionally);
        try {
            ConnectorDTO connector = applied.orTimeout(TIMEOUT_HOURS, TimeUnit.HOURS).join();
            return new AcetlSuggestion(List.copyOf(nodes), connector, effort.efforts());
        } finally {
            events.cancel();
        }
    }

    private String keycloakId() {
        return config.user().systemUserName();
    }

    private static TransformerAssistantMessageDTO apply(List<TransformerAssistantMessageDTO> nodes) {
        TransformerAssistantMessageDTO apply = new TransformerAssistantMessageDTO(APPLY);
        apply.setSchemaIds(nodes.stream().filter(AcetlAssistant::isFound).map(TransformerAssistantMessageDTO::getSchemaId).toList());
        return apply;
    }
}
