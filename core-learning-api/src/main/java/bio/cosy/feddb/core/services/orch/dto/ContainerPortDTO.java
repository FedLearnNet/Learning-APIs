package bio.cosy.feddb.core.services.orch.dto;

import lombok.Data;

@Data
public class ContainerPortDTO {

    private Integer privatePort;

    private Integer publicPort;

    private String protocol;
}
