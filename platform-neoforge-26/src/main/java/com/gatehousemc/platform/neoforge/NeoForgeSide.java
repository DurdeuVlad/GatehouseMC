package com.gatehousemc.platform.neoforge;

import net.neoforged.fml.loading.FMLEnvironment;

/** Asks the loader which side this is. The call changed after Minecraft 1.21.1. */
final class NeoForgeSide {
    private NeoForgeSide() {}

    static boolean isDedicatedServer() { return FMLEnvironment.getDist().isDedicatedServer(); }
}
