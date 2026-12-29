package de.unihamburg.daibetes.api.feddbclient;

import bio.cosy.feddb.core.helper.JacksonHelper;
import bio.cosy.feddb.core.api.query.QueryClientResponseDTO;
import bio.cosy.feddb.core.api.socket.*;
import bio.cosy.feddb.core.api.tre.TreSourceDTO;
import bio.cosy.feddb.core.services.orch.dto.SystemComputingInfoDTO;
import de.unihamburg.daibetes.api.project.training.federated.FederatedTrainingBO;
import de.unihamburg.daibetes.api.project.training.federated.FederatedTrainingFlowerAggregatorBO;
import de.unihamburg.daibetes.api.project.training.result.RunResultRequestBO;
import de.unihamburg.daibetes.api.query.response.QueryResponseBO;
import de.unihamburg.daibetes.api.query.statistics.DataStatisticsResponseBO;
import io.quarkus.arc.log.LoggerName;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class FLNetClientWebsocketHandlerBO {
    private final Map<String, SystemComputingInfoDTO> systems = new ConcurrentHashMap<>();
    // external databases of the connected clients
    private final Map<String, List<TreSourceDTO>> treSources = new ConcurrentHashMap<>();
    @Inject
    QueryResponseBO queryResponseBO;
    @Inject
    DataStatisticsResponseBO dataStatisticsResponseBO;
    @Inject
    RunResultRequestBO runMetricsRequestBO;
    @Inject
    FederatedTrainingBO federatedTrainingBO;
    @Inject
    FederatedTrainingFlowerAggregatorBO flowerAggregatorBO;

    @Inject
    FLNetClientBroadcastBO broadcastBO;
    @Inject
    RelayCertSignBO relayCertSignBO;
    @Inject
    FlowerSupernodeRegistrationBO flowerSupernodeRegistrationBO;

    @LoggerName("FLNetClientWebsocketHandler")
    Logger logger;

    public Map<String, SystemComputingInfoDTO> getSystems() {
        return Map.copyOf(systems);
    }

    public void removeSystem(String connectionId) {
        systems.remove(connectionId);
        treSources.remove(connectionId);
    }

    public List<TreSourceDTO> listTreSources() {
        return treSources.values().stream().flatMap(List::stream).toList();
    }

    /**
     * Handles a request to sign the relay certificate of a client and answers on the same connection.
     * Not transactional on purpose: it calls the relay server.
     */
    public <T> void handleRelayCert(final FedDBClientDataDTO<T> m, final String connectionId) {
        RelayCertSignRequestDTO request = JacksonHelper.newJsonMapper().convertValue(m.getMessage(), RelayCertSignRequestDTO.class);
        broadcastBO.sendRelayCertResponse(connectionId, relayCertSignBO.sign(request, connectionId));
    }

    /**
     * Forwards a clinic's Flower SuperNode key to the step's aggregator; the answer comes back asynchronously.
     * Not transactional on purpose: it talks to the aggregator's connection.
     */
    public <T> void handleFlowerSupernodeKey(final FedDBClientDataDTO<T> m, final String connectionId) {
        FlowerSupernodeKeyRequestDTO request = new ObjectMapper().convertValue(m.getMessage(), FlowerSupernodeKeyRequestDTO.class);
        flowerSupernodeRegistrationBO.forward(request, connectionId);
    }

    @Transactional
    public <T> void handle(FedDBClientDataDTO<T> m, String connectionId, String clientName) {
        ObjectMapper objectMapper = JacksonHelper.newJsonMapper();

        if (m.getMessageType().equals(FedDBClientTypeEnum.SYSTEM_INFO)) {
            systems.put(connectionId, objectMapper.convertValue(m.getMessage(), SystemComputingInfoDTO.class));
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.TRE_SOURCES)) {
            treSources.put(connectionId, List.of(objectMapper.convertValue(m.getMessage(), TreSourceDTO[].class)));
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.EXISTING_QUERY)) {
            QueryClientResponseDTO query = objectMapper.convertValue(m.getMessage(), QueryClientResponseDTO.class);
            Log.infof("Received query response from %s", query);
            queryResponseBO.saveResponse(query, connectionId, clientName);
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.DATA_STATISTICS)) {
            DataStatisticsResponseClientDTO query = objectMapper.convertValue(m.getMessage(), DataStatisticsResponseClientDTO.class);
            dataStatisticsResponseBO.saveResponse(query);
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.LEARNING_QUERY)) {
            LearningQueryClientResponseDTO query = objectMapper.convertValue(m.getMessage(), LearningQueryClientResponseDTO.class);
            federatedTrainingBO.acceptTransactional(
                    query.getGlobalFLExperimentUniqueId(),
                    query.getCount(),
                    query.getUniqueRandomClinicId(),
                    query.getModelCanBePublic()
            );
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.UPDATE_LEARNING)) {
            LearningClientSyncResponseDTO response = objectMapper.convertValue(m.getMessage(), LearningClientSyncResponseDTO.class);
            federatedTrainingBO.updateTransactional(response);
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.CURRENT_LEARNINGS)) {
            CurrentLearningClientSyncResponseDTO response = objectMapper.convertValue(m.getMessage(), CurrentLearningClientSyncResponseDTO.class);
            broadcastBO.syncLearningConnection(connectionId, response);
            // FLOWER_RUN_ENDED is sent once; a clinic that was disconnected then gets it now.
            flowerAggregatorBO.findEndedFlowerRunsTransactional(response.getCurrentGlobalUqLearningIds())
                    .forEach(ended -> broadcastBO.sendFlowerRunEnded(connectionId, ended));
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.RUN_METRICS)) {
            RunMetricsResponseClientDTO response = objectMapper.convertValue(m.getMessage(), RunMetricsResponseClientDTO.class);
            runMetricsRequestBO.saveResponse(response);
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.NO_RESPONSE)) {
            logger.info("No response received from client: " + connectionId);
        }

        if (m.getMessageType().equals(FedDBClientTypeEnum.ERROR)) {
            logger.warn("Error received from client: " + connectionId);
        }
    }
}
