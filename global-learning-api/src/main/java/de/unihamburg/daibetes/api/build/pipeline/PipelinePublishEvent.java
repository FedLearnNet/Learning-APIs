package de.unihamburg.daibetes.api.build.pipeline;

import de.unihamburg.daibetes.api.app.version.FederatedAppPublishDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PipelinePublishEvent {
    private Long pipelineId;
    private Long appVersionId;
    private FederatedAppPublishDTO publishRequest;
}
