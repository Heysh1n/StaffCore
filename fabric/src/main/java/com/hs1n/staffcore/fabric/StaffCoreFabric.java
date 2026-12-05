package com.hs1n.staffcore.fabric;

import com.hs1n.staffcore.StaffCore;
import net.fabricmc.api.ModInitializer;

public final class StaffCoreFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        StaffCore.init();
    }
}
