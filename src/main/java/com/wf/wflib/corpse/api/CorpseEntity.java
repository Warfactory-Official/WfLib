package com.wf.wflib.corpse.api;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.corpse.CorpseConfig;
import com.wf.wflib.backpack.api.Backpacks;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.DoubleTag;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.platform.world.Levels;

/**
 * Dead player's body: entries = stack + the slot it was worn in ({@link CorpseSlot}); null kind => loose drop. Body =
 * inert ragdoll, persisted as {@link Ragdolls#state}. Equipment drawn = what is still in the dead player's armour,
 * hand and offhand slots.
 */
public class CorpseEntity extends LivingEntity implements Leashable {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> NAME =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> SKIN =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> SKIN_SIGNATURE =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> PARTS =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BYTE);
    /** Worn backpack / carrier / mask, contents stripped. */
    private static final EntityDataAccessor<ItemStack> BACKPACK =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> CARRIER =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> MASK =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.ITEM_STACK);

    /** Lit with flint and steel: burns for {@link CorpseConfig#BURN_TICKS}, then is destroyed. */
    private static final EntityDataAccessor<Boolean> BURNING =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BOOLEAN);

    /** Eaten to the bone. */
    private static final EntityDataAccessor<Boolean> SKELETON =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BOOLEAN);
    /** On somebody's shoulder or back. */
    private static final EntityDataAccessor<Boolean> LIFTED =
            SynchedEntityData.defineId(CorpseEntity.class, EntityDataSerializers.BOOLEAN);

    /** Bites to the bone: one glyphid about two minutes, a full ring about a quarter of one. */
    private static final int FLESH = 160;
    /** Longest a body is hauled, ticks, over all its carriers. */
    private static final int HAUL_TICKS = 20 * 60;

    /** Menu / view range, feet to feet. */
    public static final double REACH = 8;
    /** Inventory keys: armour FEET..HEAD = 36..39, offhand 40. */
    private static final int ARMOR_KEY = 36, OFFHAND_KEY = 40;

    public static final class Entry {
        public final @Nullable ResourceLocation kind;
        public final String key;
        ItemStack stack;

        Entry(@Nullable ResourceLocation kind, String key, ItemStack stack) {
            this.kind = kind;
            this.key = key;
            this.stack = stack;
        }

        public ItemStack stack() {
            return stack;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final NonNullList<ItemStack> armor = NonNullList.withSize(4, ItemStack.EMPTY);
    private final NonNullList<ItemStack> hands = NonNullList.withSize(2, ItemStack.EMPTY);
    private int selected;
    private int age;
    private int emptyAge = -1;
    private @Nullable double[] savedBody;
    private @Nullable GameProfile profile;
    /** Render thread, during one draw: camera inside the head => nothing worn on it. */
    public boolean headHidden;
    private @Nullable LeashData leashData;
    private int burnAge;
    private int bites, haulAge;
    private final CorpseFeast feast = new CorpseFeast(this);

    public CorpseEntity(EntityType<? extends CorpseEntity> type, Level level) {
        super(type, level);
        blocksBuilding = false;
    }

    /** Server, before spawning. */
    public void setup(GameProfile profile, byte parts, Collection<Entry> taken, int selectedHotbar) {
        entityData.set(OWNER, Optional.of(profile.getId()));
        entityData.set(NAME, profile.getName());
        Property textures = profile.getProperties().get("textures").stream().findFirst().orElse(null);
        if (textures != null) {
            entityData.set(SKIN, textures.value());
            entityData.set(SKIN_SIGNATURE, textures.signature() == null ? "" : textures.signature());
        }
        entityData.set(PARTS, parts);
        entries.addAll(taken);
        selected = selectedHotbar;
        changed();
    }

    public static Entry entry(@Nullable ResourceLocation kind, String key, ItemStack stack) {
        return new Entry(kind, key, stack);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
        builder.define(NAME, "");
        builder.define(SKIN, "");
        builder.define(SKIN_SIGNATURE, "");
        builder.define(PARTS, (byte) 0);
        builder.define(BACKPACK, ItemStack.EMPTY);
        builder.define(CARRIER, ItemStack.EMPTY);
        builder.define(MASK, ItemStack.EMPTY);
        builder.define(BURNING, false);
        builder.define(SKELETON, false);
        builder.define(LIFTED, false);
    }

    public Optional<UUID> owner() {
        return entityData.get(OWNER);
    }

    public String ownerName() {
        return entityData.get(NAME);
    }

    /** Owner's profile with the skin captured at death. */
    public GameProfile profile() {
        if (profile == null) {
            profile = new GameProfile(owner().orElse(new UUID(0, 0)), ownerName());
            String skin = entityData.get(SKIN);
            if (!skin.isEmpty()) {
                String sig = entityData.get(SKIN_SIGNATURE);
                profile.getProperties().put("textures", new Property("textures", skin, sig.isEmpty() ? null : sig));
            }
        }
        return profile;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == OWNER || key == NAME || key == SKIN || key == SKIN_SIGNATURE) {
            profile = null;
        }
    }

    public boolean partShown(PlayerModelPart part) {
        return (entityData.get(PARTS) & part.getMask()) != 0;
    }

    public ItemStack backpack() {
        return entityData.get(BACKPACK);
    }

    public ItemStack carrier() {
        return entityData.get(CARRIER);
    }

    public ItemStack mask() {
        return headHidden ? ItemStack.EMPTY : entityData.get(MASK);
    }

    public List<Entry> entries() {
        return entries;
    }

    /** Entry worn in {@code (kind, key)}, else null. */
    public @Nullable Entry at(ResourceLocation kind, String key) {
        for (Entry e : entries) {
            if (kind.equals(e.kind) && key.equals(e.key)) {
                return e;
            }
        }
        return null;
    }

    /** Entries without a fixed menu position: {@link CorpseMenu#fixed}. */
    public List<Entry> extras() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) {
            if (!CorpseMenu.fixed(e)) {
                out.add(e);
            }
        }
        return out;
    }

    /** After any entry edit: empties pruned, drawn equipment and worn gear refreshed. */
    public void changed() {
        entries.removeIf(e -> e.stack.isEmpty());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            int key = switch (slot.getType()) {
                case HUMANOID_ARMOR -> ARMOR_KEY + slot.getIndex();
                case HAND -> slot == EquipmentSlot.MAINHAND ? selected : OFFHAND_KEY;
                default -> -1;
            };
            Entry e = key < 0 ? null : at(Corpses.INVENTORY, Integer.toString(key));
            setItemSlot(slot, e == null ? ItemStack.EMPTY : e.stack.copy());
        }
        Entry pack = at(Corpses.BACKPACK, "");
        entityData.set(BACKPACK, pack == null || !WFSystems.enabled("backpack") ? ItemStack.EMPTY
                : Backpacks.shown(pack.stack));
        Entry carrier = at(Corpses.CARRIER, "");
        entityData.set(CARRIER, carrier == null || !WFSystems.enabled("backpack") ? ItemStack.EMPTY
                : Backpacks.shown(carrier.stack));
        Entry mask = at(Corpses.MASK, "");
        entityData.set(MASK, mask == null || !WFSystems.enabled("backpack") ? ItemStack.EMPTY
                : Backpacks.shown(mask.stack));
    }

    /** Every entry back into its slot when free, else the inventory; the rest stays. */
    public void transfer(ServerPlayer to) {
        for (Entry e : entries) {
            CorpseSlot kind = e.kind == null ? null : Corpses.slot(e.kind);
            if (kind != null && kind.put(to, e.key, e.stack)) {
                e.stack = ItemStack.EMPTY;
            } else {
                to.getInventory().add(e.stack);
            }
        }
        changed();
    }

    public boolean mayOpen(Player player) {
        return !CorpseConfig.ONLY_OWNER.get() || owner().map(player.getUUID()::equals).orElse(true)
                || player.hasPermissions(2);
    }

    public boolean skeleton() {
        return entityData.get(SKELETON);
    }

    public CorpseFeast feast() {
        return feast;
    }

    /** Server. */
    public boolean edible() {
        return !skeleton() && !burning() && !isRemoved() && Ragdolls.active(this);
    }

    /** Server: one bite taken; the last one leaves the skeleton. */
    public void bitten() {
        ServerLevel server = (ServerLevel) level();
        emptyAge = -1;
        Levels.crumbs(server, Items.BEEF, position().add(0, 0.25, 0), 4, 0.25, 0.06);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EAT, SoundSource.HOSTILE, 0.7F,
                0.5F + random.nextFloat() * 0.25F);
        if (++bites >= FLESH) {
            entityData.set(SKELETON, true);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.SKELETON_HURT, SoundSource.HOSTILE, 0.8F, 0.7F);
        }
    }

    /** Server: may still be dragged off. */
    public boolean haulable() {
        return haulAge < HAUL_TICKS && !isLeashed();
    }

    /** Server, every tick on a scavenger's back; false => far enough. */
    public boolean hauled() {
        emptyAge = -1;
        haulAge++;
        return haulable();
    }

    /** Server: eaten where it lies from now on. */
    public void settle() {
        haulAge = HAUL_TICKS;
    }

    public boolean burning() {
        return entityData.get(BURNING);
    }

    /** Server: sets the body alight; false when already burning. */
    public boolean ignite() {
        if (burning() || level().isClientSide) {
            return false;
        }
        entityData.set(BURNING, true);
        burnAge = 0;
        if (isLeashed()) {
            dropLeash(true, false); // the lead burns with it
        }
        Ragdolls.carry(this, null);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.FLINT_AND_STEEL)) {
            if (!level().isClientSide && ignite()) {
                held.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        // A lead goes on (or comes off) like on any animal, before the menu.
        if (held.is(Items.LEAD) || getLeashHolder() == player) {
            InteractionResult lead = super.interact(player, hand);
            if (lead != InteractionResult.PASS) {
                return lead;
            }
        }
        if (!(player instanceof ServerPlayer viewer)) {
            return InteractionResult.SUCCESS;
        }
        if (!mayOpen(viewer)) {
            viewer.displayClientMessage(Component.translatable("wflib.corpse.not_yours"), true);
            return InteractionResult.FAIL;
        }
        viewer.openMenu(new SimpleMenuProvider((id, inv, p) -> new CorpseMenu(id, inv, this), getDisplayName()),
                buf -> buf.writeVarInt(getId()));
        return InteractionResult.SUCCESS;
    }

    @Override
    public @Nullable LeashData getLeashData() {
        return leashData;
    }

    @Override
    public void setLeashData(@Nullable LeashData data) {
        leashData = data;
    }

    @Override
    public boolean canBeLeashed() {
        return !burning();
    }

    /** The body is lying down: the lead ties at the torso, not at standing eye height. */
    @Override
    public Vec3 getLeashOffset() {
        return new Vec3(0, 0.25, 0);
    }

    /** The lead is tied to the holder at waist height. */
    private static final double HOLD_HEIGHT = 0.9;
    /** Rope length, blocks, trailing along the ground; and hauled short when the holder stands higher than the body. */
    private static final double TRAIL = 2.0, HAULED = 1.0;
    /** Holder this much above the torso: the rope is reeled in (1 m/s) to bring the body up; otherwise let out again. */
    private static final double HAUL_ABOVE = 1.2;
    private double rope = TRAIL;

    /** Server, every tick on a lead: a real rope from the torso to the holder (see {@code Ragdolls.tether}). */
    private void pullOnLead() {
        Entity holder = getLeashHolder();
        if (holder == null || holder.level() != level()) {
            rope = TRAIL;
            return;
        }
        Vec3 anchor = holder.position().add(0, HOLD_HEIGHT, 0);
        double above = anchor.y - Ragdolls.torsoY(this);   // NaN until the body simulates: then it is let out
        double target = above > HAUL_ABOVE ? HAULED : TRAIL;
        rope += Math.max(-0.05, Math.min(0.05, target - rope));
        Ragdolls.tether(this, anchor, rope);
    }

    /** The rope above replaces vanilla's elastic nudge, which a ragdoll ignores. */
    @Override
    public void elasticRangeLeashBehaviour(Entity holder, float distance) {
    }

    /** Burning is drawn even though the body is fire immune to the world. */
    @Override
    public boolean displayFireAnimation() {
        return burning();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        if (!Ragdolls.active(this)) {
            if (savedBody != null) {
                Ragdolls.restore(this, savedBody);
                savedBody = null;
            } else {
                Ragdolls.handOff(this, this);
            }
        }
        entityData.set(LIFTED, Ragdolls.carrier(this) != null);
        if (isLeashed()) {
            pullOnLead();
        }
        if (burning()) {
            burnTick();
            if (isRemoved()) {
                return;
            }
        }
        age++;
        int force = CorpseConfig.FORCE_DESPAWN_TICKS.get();
        if (force >= 0 && age > force) {
            discard();
            return;
        }
        if (!entries.isEmpty()) {
            emptyAge = -1;
        } else if (emptyAge < 0) {
            emptyAge = age;
        } else if (age - emptyAge >= CorpseConfig.EMPTY_DESPAWN_TICKS.get()) {
            discard();
        }
    }

    private void burnTick() {
        burnAge++;
        if (isInWaterOrRain()) {
            entityData.set(BURNING, false);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 1.0F);
            return;
        }
        if (level() instanceof ServerLevel server) {
            if (burnAge % 4 == 0) {
                server.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.3, getZ(), 3, 0.5, 0.15, 0.5, 0.01);
            }
            if (burnAge % 10 == 0) {
                server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.5, getZ(), 2, 0.4, 0.2, 0.4, 0.02);
            }
        }
        if (burnAge % 40 == 1) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.8F, 1.0F);
        }
        if (burnAge >= CorpseConfig.BURN_TICKS.get()) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_BURN, SoundSource.BLOCKS, 1.0F, 1.0F);
            discard(); // what it held drops where it burned
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !level().isClientSide) {
            if (isLeashed()) {
                dropLeash(true, true);
            }
            for (Entry e : entries) {
                Containers.dropItemStack(level(), getX(), getY() + 0.3, getZ(), e.stack);
            }
            entries.clear();
        }
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide) {
            Ragdolls.hit(this, source, amount);
        }
        return false;
    }

    @Override
    public void kill() {
        remove(RemovalReason.KILLED);
    }

    @Override
    public void travel(Vec3 input) {
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Override
    protected void pushEntities() {
    }

    /** Carried: the crosshair passes through to what the carrier looks at, rounds to the carrier. */
    @Override
    public boolean isPickable() {
        return super.isPickable() && !entityData.get(LIFTED);
    }

    /** Not a target for mobs. */
    @Override
    public boolean attackable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean shouldShowName() {
        return false;
    }

    @Override
    public Component getName() {
        return Component.translatable("wflib.corpse.of", ownerName());
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return armor;
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        if (headHidden && slot == EquipmentSlot.HEAD) {
            return ItemStack.EMPTY;
        }
        return switch (slot.getType()) {
            case HAND -> hands.get(slot.getIndex());
            case HUMANOID_ARMOR -> armor.get(slot.getIndex());
            default -> ItemStack.EMPTY;
        };
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        switch (slot.getType()) {
            case HAND -> hands.set(slot.getIndex(), stack);
            case HUMANOID_ARMOR -> armor.set(slot.getIndex(), stack);
            default -> {
            }
        }
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        GameProfile profile = profile();
        Nbt.putUUID(tag, "Owner", profile.getId());
        tag.putString("OwnerName", profile.getName());
        tag.putString("Skin", entityData.get(SKIN));
        tag.putString("SkinSignature", entityData.get(SKIN_SIGNATURE));
        tag.putByte("Parts", entityData.get(PARTS));
        tag.putInt("Selected", selected);
        tag.putInt("Age", age);
        tag.putInt("EmptyAge", emptyAge);
        tag.putBoolean("Burning", burning());
        tag.putInt("BurnAge", burnAge);
        tag.putBoolean("Skeleton", skeleton());
        tag.putInt("Bites", bites);
        tag.putInt("HaulAge", haulAge);
        writeLeashData(tag, leashData);
        ListTag list = new ListTag();
        for (Entry e : entries) {
            CompoundTag t = new CompoundTag();
            if (e.kind != null) {
                t.putString("Kind", e.kind.toString());
            }
            t.putString("Key", e.key);
            t.put("Item", e.stack.saveOptional(registryAccess()));
            list.add(t);
        }
        tag.put("Entries", list);
        double[] body = level().isClientSide ? null : Ragdolls.state(this);
        if (body == null) {
            body = savedBody;
        }
        if (body != null) {
            ListTag b = new ListTag();
            for (double d : body) {
                b.add(DoubleTag.valueOf(d));
            }
            tag.put("Body", b);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(OWNER, Optional.of(Nbt.getUUID(tag, "Owner")));
        entityData.set(NAME, Nbt.getString(tag, "OwnerName"));
        entityData.set(SKIN, Nbt.getString(tag, "Skin"));
        entityData.set(SKIN_SIGNATURE, Nbt.getString(tag, "SkinSignature"));
        entityData.set(PARTS, Nbt.getByte(tag, "Parts"));
        selected = Nbt.getInt(tag, "Selected");
        age = Nbt.getInt(tag, "Age");
        emptyAge = Nbt.getInt(tag, "EmptyAge");
        entityData.set(BURNING, Nbt.getBoolean(tag, "Burning"));
        burnAge = Nbt.getInt(tag, "BurnAge");
        entityData.set(SKELETON, Nbt.getBoolean(tag, "Skeleton"));
        bites = Nbt.getInt(tag, "Bites");
        haulAge = Nbt.getInt(tag, "HaulAge");
        leashData = readLeashData(tag);
        entries.clear();
        ListTag list = Nbt.getList(tag, "Entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = Nbt.getCompound(list, i);
            ItemStack stack = ItemStack.parseOptional(registryAccess(), Nbt.getCompound(t, "Item"));
            entries.add(new Entry(Nbt.contains(t, "Kind") ? Ids.parse(Nbt.getString(t, "Kind")) : null,
                    Nbt.getString(t, "Key"), stack));
        }
        ListTag b = Nbt.getList(tag, "Body", Tag.TAG_DOUBLE);
        savedBody = b.size() == Ragdolls.STATE ? new double[Ragdolls.STATE] : null;
        if (savedBody != null) {
            for (int i = 0; i < savedBody.length; i++) {
                savedBody[i] = Nbt.getDouble(b, i);
            }
        }
        changed();
    }
}
