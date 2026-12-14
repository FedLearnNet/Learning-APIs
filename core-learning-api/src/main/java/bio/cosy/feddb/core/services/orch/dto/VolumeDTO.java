package bio.cosy.feddb.core.services.orch.dto;

import lombok.Data;

import java.util.Map;

// docker volume or kubernetes persistent volume claim as returned by the orchestration API
@Data
public class VolumeDTO {

    private String name;

    private Map<String, String> labels;

    // docker volume driver or kubernetes storage class
    private String driver;

    // path on the docker host or the bound persistent volume
    private String mountpoint;

    private Map<String, String> options;
}
