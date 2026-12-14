package bio.cosy.feddb.core.services.orch.dto;

// docker states as sent by the orchestration API; kubernetes pod phases are mapped onto them
public enum ContainerState {
    CREATED,
    RUNNING,
    PAUSED,
    RESTARTING,
    REMOVING,
    EXITED,
    DEAD,
    UNKNOWN
}
