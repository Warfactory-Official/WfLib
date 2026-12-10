package com.wf.wflib.backpack.api;

/** {@link WornGear#MASK}; {@link #model} glTF rooted at the {@code head} bone. */
public abstract class MaskItem extends BackpackItem {

    protected MaskItem(Properties properties) {
        super(properties);
    }

    @Override
    public WornGear gear() {
        return WornGear.MASK;
    }
}
