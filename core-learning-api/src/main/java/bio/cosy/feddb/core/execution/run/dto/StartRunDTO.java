package bio.cosy.feddb.core.execution.run.dto;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import lombok.Data;
import lombok.ToString;

import java.util.LinkedHashMap;
import java.util.List;

@Data
public class StartRunDTO {
    private Long id;

    // A persistent development engine receives a credential for each execution it serves.
    private Long executionId;
    @ToString.Exclude
    private String executionApiKey;

    private RunStatusTypes status;

    private LinkedHashMap<String, Object> hyperParams;
    private LinkedHashMap<String, Object> inputData;
    private LinkedHashMap<String, String> inputFilePaths;

    private boolean supportFederatedLearning;
    private boolean isTrainable;

    private Long federatedAppId;
    private Long federatedAppVersionId;

    // Federated relay/participant config for a START_FEDERATED_RUN. Populated from the step's relay
    // info; the app requires a non-empty participants list (otherwise: "No participants configured").
    private List<FederatedRunParticipantDTO> participants;
    private FederatedRunConfigDTO config;
    private Boolean startAggregator;
    // True when startAggregator is set and this participant has no input data of its own (e.g. the
    // platform running as aggregator) - tells pyfedappwrap not to build a training app for it.
    private Boolean aggregatorOnly;
    private Integer totalRounds;
    private boolean distributedTest;

    // The app (pyfedappwrap) runs a federated start with FL-Net or Flower; ignored for other starts.
    private CommunicationEngine communicationEngine = CommunicationEngine.FL_NET;
}
