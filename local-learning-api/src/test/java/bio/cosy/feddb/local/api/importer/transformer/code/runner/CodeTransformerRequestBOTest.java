package bio.cosy.feddb.local.api.importer.transformer.code.runner;

import bio.cosy.feddb.core.execution.run.dto.AppMessageWrapperDTO;
import bio.cosy.feddb.core.execution.run.types.AppMessageTypeEnum;
import bio.cosy.feddb.local.api.importer.run.AppTransformerSessionFailure;
import bio.cosy.feddb.local.api.importer.transformer.code.check.CodeTransformerCheckDTO;
import bio.cosy.feddb.local.api.importer.transformer.code.check.CodeTransformerCheckResultDTO;
import io.quarkus.websockets.next.WebSocketConnection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CodeTransformerRequestBOTest {

    private final CodeTransformerRequestBO requestBO = new CodeTransformerRequestBO();
    private final CodeTransformerContainerBO containerBO = mock(CodeTransformerContainerBO.class);
    private final WebSocketConnection connection = mock(WebSocketConnection.class);

    @BeforeEach
    void setUp() {
        requestBO.containerBO = containerBO;
        requestBO.objectMapper = new JsonMapper();
        when(containerBO.connection("user")).thenReturn(connection);
    }

    @Test
    void checkReturnsTheRunnerResult() {
        doAnswer(invocation -> {
            AppMessageWrapperDTO<CodeTransformerCheckDTO> sent = invocation.getArgument(0);
            assertEquals(AppMessageTypeEnum.TRANSFORMATION_CHECK, sent.getType());
            requestBO.complete(Map.of("requestId", sent.getMessage().getRequestId(), "isSuccess", true,
                    "message", "ok", "inputKeys", List.of("a")));
            return null;
        }).when(connection).sendTextAndAwait(any(AppMessageWrapperDTO.class));

        CodeTransformerCheckResultDTO result = requestBO.check(new CodeTransformerCheckDTO(), "user");

        assertTrue(result.getIsSuccess());
        assertEquals(List.of("a"), result.getInputKeys());
    }

    @Test
    void failingRunnerIsReportedAndStopped() {
        when(containerBO.connection("user")).thenThrow(new AppTransformerSessionFailure("gone"));

        CodeTransformerCheckResultDTO result = requestBO.check(new CodeTransformerCheckDTO(), "user");

        assertFalse(result.getIsSuccess());
        assertEquals("gone", result.getMessage());
        verify(containerBO).stop();
        verify(connection, never()).sendTextAndAwait(any(AppMessageWrapperDTO.class));
    }
}
