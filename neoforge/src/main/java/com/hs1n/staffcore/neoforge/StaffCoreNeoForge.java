package com.hs1n.staffcore.neoforge;

import com.hs1n.staffcore.StaffCore;
import net.neoforged.fml.common.Mod;

@Mod(StaffCore.MOD_ID)
public final class StaffCoreNeoForge {
    public StaffCoreNeoForge() {
        StaffCore.init();
    }
}
