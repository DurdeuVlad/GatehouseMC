package com.gatehousemc;

import com.gatehousemc.domain.PlayerIdentity;
import com.gatehousemc.domain.PlayerIdentity.Origin;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerIdentityTest {
    private static final UUID MOJANG = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void keepsTheUuidMinecraftObserved() {
        PlayerIdentity notch = PlayerIdentity.of(MOJANG, "Notch");

        assertEquals(MOJANG, notch.uuid());
        assertEquals(Origin.ONLINE, notch.origin());
    }

    @Test
    void recognisesOfflineAndBedrockProfiles() {
        assertEquals(Origin.OFFLINE, PlayerIdentity.of("Notch").origin());
        assertEquals(Origin.OFFLINE, PlayerIdentity.of(null, "Notch").origin());
        assertEquals(Origin.BEDROCK, PlayerIdentity.of(new UUID(0, 2535412345678901L), ".Steve").origin());
    }

    @Test
    void acceptsJavaAndFloodgateNamesOnly() {
        for (String name : new String[]{"A", "Alice_01", "SixteenCharsName", ".Steve", "*Steve", "+Steve"}) {
            assertTrue(PlayerIdentity.isValidUsername(name), name);
        }
        for (String name : new String[]{null, "", ".", "SeventeenCharName", ".SixteenCharsName", "a b", "@everyone", "..Steve"}) {
            assertFalse(PlayerIdentity.isValidUsername(name), String.valueOf(name));
        }
    }
}
