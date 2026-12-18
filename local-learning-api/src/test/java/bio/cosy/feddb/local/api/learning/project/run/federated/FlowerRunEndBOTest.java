package bio.cosy.feddb.local.api.learning.project.run.federated;

import bio.cosy.feddb.core.api.socket.FlowerRunEndedDTO;
import bio.cosy.feddb.core.execution.run.dto.AppMessageWrapperDTO;
import bio.cosy.feddb.core.execution.run.types.AppMessageTypeEnum;
import bio.cosy.feddb.core.execution.run.types.RunStatusTypes;
import bio.cosy.feddb.local.api.learning.project.LearningProjectAO;
import bio.cosy.feddb.local.api.learning.project.LearningProjectEntity;
import bio.cosy.feddb.local.api.workflow.node.WorkflowNodeEntity;
import bio.cosy.feddb.local.execution.attempt.ExecutionAttemptEntity;
import bio.cosy.feddb.local.execution.run.ExecutionRunBO;
import bio.cosy.feddb.local.execution.run.ExecutionRunEntity;
import bio.cosy.feddb.local.execution.step.ExecutionRunStepEntity;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FlowerRunEndBOTest {

    private static final String EXPERIMENT = "experiment-1";
    private static final String NODE = "node-1";

    private final FlowerRunEndBO bo = new FlowerRunEndBO();
    private final ExecutionRunEntity run = new ExecutionRunEntity();

    FlowerRunEndBOTest() {
        bo.projectAO = mock(LearningProjectAO.class);
        bo.executionRunBO = mock(ExecutionRunBO.class);
        LearningProjectEntity project = new LearningProjectEntity();
        project.setRun(run);
        when(bo.projectAO.findByRequestIdOptional(EXPERIMENT)).thenReturn(Optional.of(project));
    }

    private ExecutionAttemptEntity attempt(String nodeId, long attemptId, RunStatusTypes status) {
        WorkflowNodeEntity node = new WorkflowNodeEntity();
        node.setNodeId(nodeId);
        ExecutionRunStepEntity step = new ExecutionRunStepEntity();
        step.setRun(run);
        step.setWorkflowNode(node);
        run.getSteps().add(step);
        ExecutionAttemptEntity attempt = new ExecutionAttemptEntity();
        attempt.setId(attemptId);
        attempt.setStep(step);
        attempt.setStatus(status);
        step.getAttempts().add(attempt);
        return attempt;
    }

    @Test
    @SuppressWarnings("unchecked")
    void handsTheEndToTheRunningAttemptOfTheStep() {
        attempt(NODE, 11L, RunStatusTypes.RUNNING);
        FlowerRunEndedDTO ended = new FlowerRunEndedDTO(EXPERIMENT, NODE);

        bo.forwardEndTransactional(ended);

        ArgumentCaptor<AppMessageWrapperDTO<?>> sent = ArgumentCaptor.forClass(AppMessageWrapperDTO.class);
        verify(bo.executionRunBO).sendToApp(eq(11L), sent.capture());
        assertEquals(AppMessageTypeEnum.FLOWER_RUN_ENDED, sent.getValue().getType());
        assertEquals(ended, sent.getValue().getMessage());
    }

    @Test
    void leavesOtherStepsAndEndedAttemptsAlone() {
        attempt("other-node", 12L, RunStatusTypes.RUNNING);
        attempt(NODE, 13L, RunStatusTypes.ERROR);

        bo.forwardEndTransactional(new FlowerRunEndedDTO(EXPERIMENT, NODE));

        verify(bo.executionRunBO, never()).sendToApp(anyLong(), any());
    }

    @Test
    void ignoresAnIncompleteMessage() {
        attempt(NODE, 11L, RunStatusTypes.RUNNING);

        bo.forwardEndTransactional(new FlowerRunEndedDTO(EXPERIMENT, null));

        verify(bo.executionRunBO, never()).sendToApp(anyLong(), any());
    }
}
