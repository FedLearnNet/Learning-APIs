package bio.cosy.feddb.core.services.orch.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

// docker host or kubernetes cluster as returned by the orchestration API
@Data
public class ContainerRuntimeInfoDTO {

    // docker or kubernetes
    private String runtime;

    private String version;

    private String name;

    private Integer nodes;

    private String operatingSystem;

    private String kernelVersion;

    private String architecture;

    private Integer cores;

    private Long memoryBytes;

    private Integer containersRunning;

    private Integer containersPaused;

    private Integer containersStopped;

    private Integer containersTotal;

    private Integer images;

    private List<ContainerRuntimeDetailDTO> details = new ArrayList<>();
}
