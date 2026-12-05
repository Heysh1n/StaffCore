package com.hs1n.staffcore;

import com.hs1n.heynightlib.HeyNightLib;
import com.hs1n.heynightlib.util.ModCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.i18n.StaffLang;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class StaffCore {
    public static final String MOD_ID = "staffcore";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private StaffCore() {
    }

    public static void init() {
        LOGGER.info("Initializing StaffCore ({}) with {}", MOD_ID, HeyNightLib.MOD_ID);
        ModCompat.ifLoaded(HeyNightLib.MOD_ID, () ->
                LOGGER.debug("{} detected {} successfully.", MOD_ID, HeyNightLib.MOD_ID)
        );
        StaffCoreConfig.load();
        StaffLang.load();
        StaffEventHooks.register();
    }
}
