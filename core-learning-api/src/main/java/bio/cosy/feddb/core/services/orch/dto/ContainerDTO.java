package bio.cosy.feddb.core.services.orch.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

// container (docker) or pod (kubernetes) as returned by the orchestration API
@Data
public class ContainerDTO {

    private String id;

    private String name;

    private String image;

    private String command;

    // unix epoch seconds
    private Long created;

    private ContainerState state;

    private String status;

    private Long exitCode;

    private Map<String, String> labels;

    private List<ContainerPortDTO> ports;

    private List<ContainerMountDTO> mounts;

    private List<ContainerNetworkDTO> networks;
}
