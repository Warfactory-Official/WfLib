/**
 * Version-sensitive Minecraft and loader API behind one signature set; code outside this package names no
 * version-divergent type or member.
 *
 * <p>Public API except {@code mixin} and {@code internal}. Every public method states its thread contract with
 * {@link com.wf.wflib.platform.threading.AnyThread}, {@link com.wf.wflib.platform.threading.MainThreadOnly} or
 * {@link com.wf.wflib.platform.threading.RegionOwned}; the contract is identical on every node.
 */
package com.wf.wflib.platform;
