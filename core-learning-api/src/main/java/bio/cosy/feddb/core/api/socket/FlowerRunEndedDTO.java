package bio.cosy.feddb.core.api.socket;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Sent by the global server to the clinics of a training once the platform's Flower aggregator of a step finished:
 * their SuperNodes are done. Without it a clinic's app counts losing the SuperLink as a failure.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FlowerRunEndedDTO {
    private String globalUniqueExperimentId;
    // Workflow node of the step the Flower run belongs to
    private String currentNodeId;
}
