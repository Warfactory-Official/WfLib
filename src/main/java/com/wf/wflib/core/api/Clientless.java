package com.wf.wflib.core.api;

import net.minecraft.world.damagesource.DamageSource;

/** Server player nobody plays: moved on the server, answers no packet. */
public interface Clientless {

    /** Movement keys let go for its next tick. */
    void letGo();

    /** Every blow, before armour and medical mods have their say. Region thread. */
    void blow(DamageSource source, float amount);
}
