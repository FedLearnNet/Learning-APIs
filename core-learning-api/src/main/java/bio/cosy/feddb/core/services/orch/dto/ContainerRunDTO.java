package bio.cosy.feddb.core.services.orch.dto;

import bio.cosy.feddb.core.base.BaseDTO;
import lombok.Data;
import lombok.EqualsAndHashCode;

// Container run as tracked by the orch-api
@EqualsAndHashCode(callSuper = true)
@Data
public class ContainerRunDTO extends BaseDTO {
    // null for pipelines
    private Long executionAttemptId;

    private String appImage;

    private String containerName;

    private String containerId;

    private ContainerRunStatus status;

    // Set once the container stopped
    private Integer exitCode;

    private Boolean removed;
}
