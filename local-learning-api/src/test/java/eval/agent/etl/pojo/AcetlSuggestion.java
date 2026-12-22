package eval.agent.etl.pojo;

import bio.cosy.feddb.local.agent.etl.transform.assistant.TransformerAssistantMessageDTO;
import bio.cosy.feddb.local.api.importer.connector.ConnectorDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The answer of the agent: its result per schema node, the connector it built and its effort per node.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AcetlSuggestion {
    private List<TransformerAssistantMessageDTO> nodes;
    private ConnectorDTO connector;
    private List<AcetlEffort> effort;
}
