package com.paybot.fabric;

import com.paybot.PayBotMod;
import net.fabricmc.api.ModInitializer;

public class PayBotFabricInit implements ModInitializer {
    @Override
    public void onInitialize() {
        FabricDependencyValidator.validate();
        com.paybot.arch.ArchitecturyPlatformBridge.initialize("fabric");
        PayBotMod.init();
        com.paybot.telemetry.FabricFastStatsIntegration.initialize();
    }
}
