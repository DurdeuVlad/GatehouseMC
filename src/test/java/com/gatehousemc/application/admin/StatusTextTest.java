package com.gatehousemc.application.admin;

import com.gatehousemc.application.GatehouseStatusService.OverallHealth;
import com.gatehousemc.application.GatehouseStatusService.ProviderSnapshot;
import com.gatehousemc.application.GatehouseStatusService.RuntimeState;
import com.gatehousemc.application.GatehouseStatusService.Snapshot;
import com.gatehousemc.i18n.Messages;
import com.gatehousemc.port.ProviderHealth;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatusTextTest {
    @Test
    void saysWhatWorksAndWhatToDoNext() {
        Messages.load("en_us");
        Snapshot snapshot = new Snapshot("9.9.9", OverallHealth.HEALTHY, RuntimeState.RUNNING, Map.of(), 2,
                0, 100, 0, 0, true, 1, List.of(
                new ProviderSnapshot("discord", ProviderHealth.SETUP_REQUIRED, "", "", ""),
                new ProviderSnapshot("telegram", ProviderHealth.DEGRADED, "", "wrong token", "")), true, false);

        assertEquals("""
                Gatehouse 9.9.9 is working.
                Players waiting: 2
                Discord: setup is not finished, run /gatehouse setup discord
                Telegram: wrong token
                Messages still to send: 1""", StatusText.render(snapshot));
    }
}
