package com.yapper.tntopt;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TntOptimizer implements ModInitializer {

    public static final String MOD_ID = "tntopt";
    public static final Logger LOGGER = LoggerFactory.getLogger("TNT Optimizer");

    @Override
    public void onInitialize() {
        Config.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties"));
        LOGGER.info(
            "quiet_fuse={} clear_path={} clear_path_max_volume={}",
            Config.quietFuse,
            Config.clearPath,
            Config.clearPathMaxVolume
        );
        Benchmark.register();
    }
}
