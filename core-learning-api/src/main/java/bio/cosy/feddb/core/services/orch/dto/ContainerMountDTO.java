package bio.cosy.feddb.core.services.orch.dto;

import lombok.Data;

@Data
public class ContainerMountDTO {

    private String name;

    private String source;

    private String destination;

    private Boolean readWrite;
}
