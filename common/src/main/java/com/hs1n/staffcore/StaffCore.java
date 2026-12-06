package com.hs1n.staffcore;

import com.hs1n.heynightlib.HeyNightLib;
import com.hs1n.heynightlib.permission.PermissionService;
import com.hs1n.heynightlib.util.ModCompat;
import com.hs1n.staffcore.compat.StaffPlaceholders;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.staff.StaffProfileManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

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
        PermissionService.registerRoleScheme(
                MOD_ID,
                List.of("media", "moder", "admin", "owner"),
                StaffProfileManager::onExternalRoleChanged
        );
        StaffPlaceholders.register(null);
        StaffEventHooks.register();
    }
}
