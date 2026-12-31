package eval.agent.etl.pipeline;

import bio.cosy.feddb.core.api.file.FileParsingSettingsDTO;
import bio.cosy.feddb.core.api.file.analytics.ColumnProfile;
import bio.cosy.feddb.core.api.model.workflow.chat.HumanInTheLoopDTO;
import bio.cosy.feddb.core.api.model.workflow.chat.HumanInTheLoopType;
import bio.cosy.feddb.core.api.model.workflow.chat.ModelWorkflowChatMessageDTO;
import bio.cosy.feddb.local.agent.etl.transform.TransformerAgentStarter;
import bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageDTO;
import bio.cosy.feddb.local.api.cohort.AutoSubscriberBO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorBO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import bio.cosy.feddb.local.api.importer.connector.input.FileUploadSettingsDTO;
import bio.cosy.feddb.local.api.importer.files.ConnectorFilesDTO;
import bio.cosy.feddb.local.api.importer.files.upload.ConnectorFileUploadBO;
import bio.cosy.feddb.local.api.importer.statistics.TransformedStatisticsBO;
import bio.cosy.feddb.local.config.FLNetClientConfig;
import eval.agent.etl.pojo.AcetlDataset;
import eval.agent.etl.pojo.AcetlSuggestion;
import eval.agent.etl.score.AcetlScoring;
import eval.agent.etl.setting.AcetlSubscription;
import io.quarkus.narayana.jta.runtime.TransactionConfiguration;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.io.File;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageType.USER_MESSAGE;

/**
 * Runs the agent on a dataset like a user: uploads the table into a cohort of the schema, starts the agent, answers
 * its question for the patient id column, leaves every other decision to the agent and collects its result per node.
 */
@ApplicationScoped
public class AcetlAssistant {

    private static final String NO_ANSWER = "I don't know, please decide from the data.";
    private static final long TIMEOUT_HOURS = 6;

    @Inject
    AutoSubscriberBO autoSubscriberBO;

    @Inject
    ConnectorFileUploadBO uploadBO;

    @Inject
    ConnectorBO connectorBO;

    @Inject
    TransformedStatisticsBO statisticsBO;

    @Inject
    TransformerAgentStarter starter;

    @Inject
    FLNetClientConfig config;

    @Inject
    ModelCallCounter calls;

    public static boolean isFound(TransformerAssistantMessageDTO node) {
        return node.getSelectedTransformer() != null && node.getSelectedTransformer().isFoundTransformer();
    }

    /**
     * The result of a node; one of the review pass replaces the first.
     */
    public static void addNode(List<TransformerAssistantMessageDTO> nodes, TransformerAssistantMessageDTO node) {
        nodes.removeIf(earlier -> Objects.equals(earlier.getSchemaId(), node.getSchemaId()));
        nodes.add(node);
    }

    /**
     * The answer to an open question: the id column when asked for the patient ID, otherwise the agent decides.
     */
    public static Optional<TransformerAssistantMessageDTO> answer(ModelWorkflowChatMessageDTO chat, String idColumn) {
        if (chat == null || chat.isDone() || chat.getHumanInTheLoop() == null || chat.getHumanInTheLoop().isEmpty()) {
            return Optional.empty();
        }
        HumanInTheLoopDTO question = chat.getHumanInTheLoop().getFirst();
        TransformerAssistantMessageDTO answer = new TransformerAssistantMessageDTO(USER_MESSAGE);
        if (question.getType() == HumanInTheLoopType.SELECT_COLUMN && question.getQuestion().contains("patient ID")) {
            answer.setColumns(List.of(idColumn));
        } else {
            answer.setMessage(NO_ANSWER);
        }
        return Optional.of(answer);
    }

    @Transactional
    @TransactionConfiguration(timeout = 3600)
    public ConnectorDTO uploadTransactional(AcetlDataset dataset) {
        String keycloakId = config.user().systemUserName();
        Long cohortId = autoSubscriberBO.ensureCohort(dataset.getName(), new AcetlSubscription(dataset), keycloakId);
        File table = AcetlScoring.resource(dataset.getSourcePath());
        FileParsingSettingsDTO parsing = FileParsingSettingsDTO.forFileName(table.getName());
        parsing.setDelimiter(dataset.getDelimiter());
        ConnectorFilesDTO file = uploadBO.uploadFileForCohort(cohortId, table,
                Path.of(dataset.getSourcePath()).getFileName().toString(), keycloakId, parsing);
        FileUploadSettingsDTO input = new FileUploadSettingsDTO();
        input.setMode("FILE");
        input.setFileId(file.getId());
        input.setDelimiter(parsing.getDelimiter());
        input.setHasHeader(parsing.isHasHeader());
        input.setFirstSheetOnly(parsing.getFirstSheetOnly());
        ConnectorDTO connector = new ConnectorDTO();
        connector.setName(dataset.getName());
        connector.setCohortId(cohortId);
        connector.setInputConfig(input);
        connector.setMergeConfig(dataset.getMerge());
        connector.setTransformer(new ArrayList<>());
        connector.setSchemaMapping(new ArrayList<>());
        return connectorBO.create(connector, false, false);
    }

    /**
     * The column profiles of the uploaded table, the tables of a zip merged.
     */
    public Map<String, ColumnProfile> fileProfiles(ConnectorDTO connector) {
        List<ColumnProfile> profiles = connector.getMergeConfig() == null
                ? statisticsBO.getSourceStatistics(connector.getCohortId(), connector.getInputConfig(), connector.getUploadInfo())
                : statisticsBO.getTransformedStatistics(connector.getCohortId(), connector.getInputConfig(), connector.getUploadInfo(),
                connector.getMergeConfig(), connector.getPivotConfig(), List.of(), List.of());
        return profiles.stream()
                .collect(Collectors.toMap(ColumnProfile::getName, Function.identity(), (first, second) -> first));
    }

    public AcetlSuggestion suggest(ConnectorDTO connector, AcetlDataset dataset, AcetlProgress progress) {
        String session = UUID.randomUUID().toString();
        String keycloakId = config.user().systemUserName();
        List<TransformerAssistantMessageDTO> nodes = new CopyOnWriteArrayList<>();
        CompletableFuture<Void> done = new CompletableFuture<>();
        AcetlEffortTracker effort = new AcetlEffortTracker(calls);
        Consumer<TransformerAssistantMessageDTO> events = message -> {
            effort.accept(message);
            progress.accept(message);
            switch (message.getType()) {
                case CHAT_MESSAGE -> answer(message.getChatMessage(), dataset.getIdColumn())
                        .ifPresent(answer -> starter.message(session, answer));
                case NODE_RESULT -> addNode(nodes, message);
                case DONE -> done.complete(null);
                case ERROR -> done.completeExceptionally(new IllegalStateException(message.getMessage()));
                default -> {
                }
            }
        };
        starter.start(session, connector, keycloakId, events);
        try {
            done.orTimeout(TIMEOUT_HOURS, TimeUnit.HOURS).join();
            List<Long> found = nodes.stream().filter(AcetlAssistant::isFound).map(TransformerAssistantMessageDTO::getSchemaId).toList();
            return new AcetlSuggestion(List.copyOf(nodes), starter.apply(session, found), effort.efforts());
        } finally {
            starter.close(session);
        }
    }
}
