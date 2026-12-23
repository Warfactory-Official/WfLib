package com.wf.wflib.core.api.client;

import net.neoforged.neoforge.client.settings.IKeyConflictContext;

/** A context that can lapse while its key is held. */
public interface ScopedKeyContext extends IKeyConflictContext { }
