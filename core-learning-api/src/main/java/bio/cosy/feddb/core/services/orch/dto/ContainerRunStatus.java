package bio.cosy.feddb.core.services.orch.dto;

// Run states from the orch-api
// INIT: before the container exists
// STARTED: created and running
// STOPPED: stopped on request
// COMPLETED, FAILED: exited on its own, exit code 0 or not
// ABORTED: start failed, its resources were removed
// UNKNOWN: vanished without a known exit
public enum ContainerRunStatus {
    INIT, STARTED, STOPPED, FAILED, COMPLETED, ABORTED, UNKNOWN;
}
