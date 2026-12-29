package de.unihamburg.daibetes.api.app;

import bio.cosy.feddb.core.api.app.CommunicationEngine;
import bio.cosy.feddb.core.api.app.FederatedAppDetailDTO;
import jakarta.ws.rs.BadRequestException;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A tool keeps the communication engine it was created with, and a Flower tool supports federated learning. */
class FederatedAppBOCommunicationEngineTest {

    private static final long APP_ID = 3L;

    private final FederatedAppBO bo = new FederatedAppBO();
    private final FederatedAppEntity stored = new FederatedAppEntity();

    FederatedAppBOCommunicationEngineTest() {
        bo.ao = mock(FederatedAppAO.class);
        when(bo.ao.findByIdOptional(APP_ID)).thenReturn(Optional.of(stored));
    }

    private FederatedAppDetailDTO update(CommunicationEngine engine, boolean federated) {
        FederatedAppDetailDTO data = new FederatedAppDetailDTO();
        data.setId(APP_ID);
        data.setCommunicationEngine(engine);
        data.setSupportsFederatedLearning(federated);
        return data;
    }

    @Test
    void anUpdateWithoutAnEngineKeepsTheStoredOne() {
        stored.setCommunicationEngine(CommunicationEngine.FLOWER);
        FederatedAppDetailDTO data = update(null, true);

        bo.keepCommunicationEngine(data);

        assertEquals(CommunicationEngine.FLOWER, data.getCommunicationEngine());
    }

    @Test
    void anUpdateNamingAnotherEngineIsRefused() {
        stored.setCommunicationEngine(CommunicationEngine.FLOWER);

        BadRequestException refused = assertThrows(BadRequestException.class,
                () -> bo.keepCommunicationEngine(update(CommunicationEngine.FL_NET, true)));
        assertTrue(refused.getMessage().contains("Set communicationEngine: FLOWER under info in the tool's app.yml"));
    }

    @Test
    void aToolFromBeforeFlowerCountsAsFlNet() {
        stored.setCommunicationEngine(null);

        assertDoesNotThrow(() -> bo.keepCommunicationEngine(update(CommunicationEngine.FL_NET, false)));
        assertThrows(BadRequestException.class, () -> bo.keepCommunicationEngine(update(CommunicationEngine.FLOWER, true)));
    }

    @Test
    void aFlowerToolWithoutFederatedLearningIsRefused() {
        stored.setCommunicationEngine(CommunicationEngine.FLOWER);

        assertThrows(BadRequestException.class, () -> bo.keepCommunicationEngine(update(CommunicationEngine.FLOWER, false)));
        assertThrows(BadRequestException.class,
                () -> FederatedAppBO.checkFlowerSupportsFederatedLearning(CommunicationEngine.FLOWER, null));
        assertDoesNotThrow(() -> FederatedAppBO.checkFlowerSupportsFederatedLearning(CommunicationEngine.FL_NET, false));
    }

    @Test
    void aNewToolLeftWithoutAnEngineIsFlNet() {
        assertEquals(CommunicationEngine.FL_NET, new AppCreateDTO().getCommunicationEngine());
    }
}
