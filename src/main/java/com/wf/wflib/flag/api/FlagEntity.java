package com.wf.wflib.flag.api;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Flag on a block. Motion is a function of the clock: no client tick state. */
public class FlagEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> FLAG =
            SynchedEntityData.defineId(FlagEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final int SUPPORT_POLL = 100;
    private static final int FACTION_POLL = 20;
    private static final float GRIP = 0.06f;
    private static final double VIEW = 128;

    private boolean painted;
    private FlagChoice choice = FlagDefaults.PLAIN;
    /** Local -> world. Pole: +Y up it, cloth rests along +X. Banner, paint: +Z out of the picture, +Y up. */
    @Nullable
    private Quaternionf facing;
    /** Picture width / height when placed. */
    private float aspect = 1.5f;
    private float roomWidth;
    private float roomHeight;
    /** Holding block, relative to {@link #blockPosition()}. */
    private BlockPos support = BlockPos.ZERO;
    private String factionFlag = "";

    public FlagEntity(EntityType<? extends FlagEntity> type, Level level) {
        super(type, level);
    }

    /** @param support block that holds it, world */
    public void set(boolean painted, FlagChoice choice, Quaternionf facing, float aspect, float roomWidth, float roomHeight,
                    BlockPos support) {
        this.painted = painted;
        this.choice = choice;
        this.facing = new Quaternionf(facing);
        this.aspect = aspect;
        this.roomWidth = roomWidth;
        this.roomHeight = roomHeight;
        this.support = support.subtract(blockPosition());
        this.factionFlag = factionNow();
        publish();
    }

    public boolean painted() {
        return painted;
    }

    public FlagChoice choice() {
        return choice;
    }

    public Quaternionf facing() {
        return facing == null ? new Quaternionf() : facing;
    }

    public float roomWidth() {
        return roomWidth;
    }

    public float roomHeight() {
        return roomHeight;
    }

    /** WarForge flag id of a {@link FlagImage.Faction}, "" = none. */
    public String factionFlag() {
        return factionFlag;
    }

    public ItemStack item() {
        return FlagContent.stack(painted, choice, factionFlag);
    }

    private String factionNow() {
        return choice.image() instanceof FlagImage.Faction faction ? WarforgeCompat.factionFlag(faction.id()) : "";
    }

    private void publish() {
        setBoundingBox(makeBoundingBox());
        CompoundTag tag = new CompoundTag();
        write(tag);
        entityData.set(FLAG, tag);
    }

    private void write(CompoundTag tag) {
        Quaternionf q = facing();
        tag.putBoolean("Painted", painted);
        tag.putBoolean("Banner", choice.banner());
        tag.putString("Image", choice.image().toString());
        tag.putString("Size", choice.size().getSerializedName());
        tag.putFloat("X", q.x);
        tag.putFloat("Y", q.y);
        tag.putFloat("Z", q.z);
        tag.putFloat("W", q.w);
        tag.putFloat("Aspect", aspect);
        tag.putFloat("RoomWidth", roomWidth);
        tag.putFloat("RoomHeight", roomHeight);
        tag.putLong("Support", support.asLong());
        tag.putString("FactionFlag", factionFlag);
    }

    private void read(CompoundTag tag) {
        painted = Nbt.getBoolean(tag, "Painted");
        FlagImage image = FlagImage.parse(Nbt.getString(tag, "Image"));
        choice = new FlagChoice(image == null ? FlagDefaults.PLAIN.image() : image,
                FlagSize.byName(Nbt.getString(tag, "Size")), Nbt.getBoolean(tag, "Banner"));
        Quaternionf q = new Quaternionf(Nbt.getFloat(tag, "X"), Nbt.getFloat(tag, "Y"), Nbt.getFloat(tag, "Z"), Nbt.getFloat(tag, "W"));
        facing = q.lengthSquared() > 0.5f ? q.normalize() : new Quaternionf();
        aspect = Nbt.getFloat(tag, "Aspect");
        roomWidth = Nbt.getFloat(tag, "RoomWidth");
        roomHeight = Nbt.getFloat(tag, "RoomHeight");
        support = BlockPos.of(Nbt.getLong(tag, "Support"));
        factionFlag = Nbt.getString(tag, "FactionFlag");
        setBoundingBox(makeBoundingBox());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FLAG, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (FLAG.equals(key) && level().isClientSide()) {
            read(entityData.get(FLAG));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        read(Nbt.getCompound(tag, "Flag"));
        publish();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        CompoundTag flag = new CompoundTag();
        write(flag);
        tag.put("Flag", flag);
    }

    @Override
    public void tick() {
        if (level().isClientSide()) {
            return;
        }
        int now = tickCount + getId();
        if (now % SUPPORT_POLL == 0 && !supported()) {
            drop();
            return;
        }
        if (now % FACTION_POLL == 0 && choice.image() instanceof FlagImage.Faction) {
            pollFaction();
        }
    }

    public void pollFaction() {
        String flag = factionNow();
        if (!flag.equals(factionFlag)) {
            factionFlag = flag;
            publish();
        }
    }

    private boolean supported() {
        BlockPos pos = blockPosition().offset(support);
        return !level().isLoaded(pos) || !level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty();
    }

    private void drop() {
        spawnAtLocation(item());
        gone();
    }

    private void gone() {
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1, 1);
        discard();
    }

    private boolean takeOff(Player player) {
        if (!player.mayBuild() || !level().mayInteract(player, blockPosition())
                || !WarforgeCompat.mayPlaceAt(level(), player.getUUID(), chunkPosition(), FlagDefaults.CLAIM_PROXY)) {
            return false;
        }
        if (!player.getAbilities().instabuild) {
            ItemStack stack = item();
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        gone();
        return true;
    }

    /** Sneak-click with an empty hand. */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!player.isShiftKeyDown() || !player.getItemInHand(hand).isEmpty()) {
            return InteractionResult.PASS;
        }
        return level().isClientSide() || takeOff(player) ? InteractionResult.sidedSuccess(level().isClientSide())
                : InteractionResult.FAIL;
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        if (attacker instanceof Player player && !level().isClientSide() && !isRemoved()) {
            takeOff(player);
        }
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide() || isRemoved() || !source.is(DamageTypeTags.IS_EXPLOSION)
                || WarforgeCompat.claimProtected(level(), source.getEntity() instanceof Player p ? p.getUUID() : null, blockPosition())) {
            return false;
        }
        drop();
        return true;
    }

    @Override
    protected AABB makeBoundingBox() {
        // Null: superclass constructor.
        if (facing == null) {
            return new AABB(position(), position()).inflate(GRIP);
        }
        float height = choice.size().height;
        if (painted) {
            return box(-roomWidth / 2, -roomHeight / 2, roomWidth / 2, roomHeight / 2);
        }
        return choice.banner() ? box(-choice.edge(aspect) / 2, -choice.drop(aspect), choice.edge(aspect) / 2, 0)
                : box(0, 0, 0, ClothMotion.POLE * height);
    }

    private AABB box(float x0, float y0, float x1, float y1) {
        AABB box = null;
        for (int i = 0; i < 4; i++) {
            Vector3f p = facing.transform(new Vector3f((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, 0));
            AABB corner = new AABB(position(), position()).move(p.x, p.y, p.z);
            box = box == null ? corner : box.minmax(corner);
        }
        return box.inflate(GRIP);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(choice.size().height * Math.max(1, aspect));
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double view = VIEW * getViewScale();
        return distance < view * view;
    }

    /** Eye height of a banner is inside its ceiling. */
    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        return painted() ? position() : getBoundingBox().getCenter();
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public ItemStack getPickResult() {
        return item();
    }
}
