package bio.cosy.feddb.core.api.pipeline;

import bio.cosy.feddb.core.base.BaseDTO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Date;

@EqualsAndHashCode(callSuper = true)
@Data
public class PipelineStepDTO extends BaseDTO {

    public Date startedAt;
    public Date finishedAt;
    public String errorCode;
    public String errorMessage;
    private StepName name;
    private PipelineStatus stepStatus;
    private String logs;
    private Integer progress;

    private Long pipelineId;
}
