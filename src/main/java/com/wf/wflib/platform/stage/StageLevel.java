package com.wf.wflib.platform.stage;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.threading.MainThreadOnly;
import dev.engine_room.flywheel.api.visualization.VisualizationLevel;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Client level of loose blocks, fully lit, no chunks or saving; sounds played in it reach the player unpositioned. Registries, recipes and rules are the joined
 * world's: discard it when that world unloads.
 */
@MainThreadOnly
public final class StageLevel extends Level implements VisualizationLevel {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final ClientLevel host;
    private final Long2ObjectMap<BlockState> blocks = new Long2ObjectLinkedOpenHashMap<>();
    private final Long2ObjectMap<BlockEntity> blockEntities = new Long2ObjectLinkedOpenHashMap<>();
    private final LongOpenHashSet hidden = new LongOpenHashSet();
    private final Set<String> reported = new HashSet<>();
    /** Types whose tick needs a real world. */
    private final Set<EntityType<?>> stuck = new HashSet<>();
    private final Holder<Biome> biome;
    private final ChunkSource chunks = new Chunks();
    private final LevelEntityGetter<Entity> entities = new LevelEntityGetterAdapter<>(new EntityLookup<>(),
            new EntitySectionStorage<>(Entity.class, at -> Visibility.TRACKED));
    private final StageVisuals visuals = new StageVisuals(this);
    private boolean audible;
    private int version;
    private boolean masked;

    private StageLevel(ClientLevel host) {
        super(host.getLevelData(), host.dimension(), host.registryAccess(), host.dimensionTypeRegistration(),
                host.getProfilerSupplier(), true, false, 0, 1000000);
        this.host = host;
        this.biome = host.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
    }

    /** Null without a joined world. */
    @Nullable
    public static StageLevel create() {
        ClientLevel host = Minecraft.getInstance().level;
        return host == null ? null : new StageLevel(host);
    }

    /** Counts block changes. */
    public int version() {
        return version;
    }

    public void clear() {
        blocks.clear();
        blockEntities.clear();
        hidden.clear();
        version++;
    }

    /**
     * Always a new block: same state with other {@code nbt} => mesh and visual are rebuilt.
     *
     * @param state block state string; unreadable => logged once, skipped
     */
    public void put(BlockPos pos, String state, @Nullable CompoundTag nbt) {
        try {
            BlockState parsed = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), state, false).blockState();
            blocks.remove(pos.asLong());
            blockEntities.remove(pos.asLong());
            setBlock(pos, parsed, Block.UPDATE_NONE, 0);
            BlockEntity be = blockEntities.get(pos.asLong());
            if (nbt != null && be != null) {
                be.loadWithComponents(nbt, registryAccess());
            }
        } catch (CommandSyntaxException | RuntimeException e) {
            report(state, e);
        }
    }

    /** Hidden blocks are left out of the mesh and do not cull their neighbours. */
    public void hide(BlockPos pos, boolean on) {
        if (on ? hidden.add(pos.asLong()) : hidden.remove(pos.asLong())) {
            version++;
        }
    }

    /** Null = unknown type or failed load, logged once. */
    @Nullable
    public Entity entity(String type, @Nullable CompoundTag nbt) {
        try {
            EntityType<?> found = BuiltInRegistries.ENTITY_TYPE.getOptional(Ids.parse(type))
                    .orElseThrow(() -> new IllegalArgumentException("unknown entity type"));
            Entity entity = found == EntityType.PLAYER ? new StagePlayer() : found.create(this);
            if (entity != null && nbt != null) {
                entity.load(nbt);
            }
            if (entity instanceof IEntityWithComplexSpawn spawned) {
                RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registryAccess(), ConnectionType.NEOFORGE);
                try {
                    spawned.writeSpawnData(buffer);
                    spawned.readSpawnData(buffer);
                } finally {
                    buffer.release();
                }
            }
            return entity;
        } catch (RuntimeException e) {
            report(type, e);
            return null;
        }
    }

    /** Drawn by a visual in place => no mesh to animate a fall with. */
    public boolean visualized(BlockPos pos) {
        BlockEntity be = blockEntities.get(pos.asLong());
        return be != null && visuals.replaces(be);
    }

    StageVisuals visuals() {
        return visuals;
    }

    /** Frees the visuals; the level is not used again. */
    public void close() {
        visuals.delete();
    }

    /** One client tick of block entities, {@code ticking} entities and visuals. */
    public void tick(Collection<Entity> ticking) {
        audible = true;
        try {
            tickBlockEntities();
            for (Entity entity : ticking) {
                if (!stuck.contains(entity.getType())) {
                    try {
                        entity.tick();
                    } catch (RuntimeException e) {
                        stuck.add(entity.getType());
                        report(entity.getType().toString(), e);
                    }
                }
            }
        } finally {
            audible = false;
        }
        visuals.tick();
    }

    @Override
    protected void tickBlockEntities() {
        for (BlockEntity be : new ArrayList<>(blockEntities.values())) {
            tick(be);
        }
    }

    @SuppressWarnings("unchecked")
    private <T extends BlockEntity> void tick(T be) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof EntityBlock block) || hidden.contains(be.getBlockPos().asLong())) {
            return;
        }
        try {
            BlockEntityTicker<T> ticker = (BlockEntityTicker<T>) block.getTicker(this, state, be.getType());
            if (ticker != null) {
                ticker.tick(this, be.getBlockPos(), state, be);
            }
        } catch (RuntimeException e) {
            drop(be, e);
        }
    }

    /** A block entity that needs a real world stays as its block model only. */
    void drop(BlockEntity be, RuntimeException cause) {
        blockEntities.remove(be.getBlockPos().asLong());
        report(String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType())), cause);
    }

    void report(String what, Exception cause) {
        if (reported.add(what)) {
            LOGGER.warn("Stage: {} not shown", what, cause);
        }
    }

    List<BlockEntity> shownBlockEntities() {
        List<BlockEntity> out = new ArrayList<>(blockEntities.size());
        for (Long2ObjectMap.Entry<BlockEntity> e : blockEntities.long2ObjectEntrySet()) {
            if (!hidden.contains(e.getLongKey())) {
                out.add(e.getValue());
            }
        }
        return out;
    }

    Iterable<Long2ObjectMap.Entry<BlockState>> blocks() {
        return blocks.long2ObjectEntrySet();
    }

    boolean hidden(long pos) {
        return hidden.contains(pos);
    }

    /** While on, hidden blocks read as air. */
    void mask(boolean on) {
        masked = on;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        long key = pos.asLong();
        BlockState state = blocks.get(key);
        return state == null || masked && hidden.contains(key) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursion) {
        long key = pos.asLong();
        BlockState old = state.isAir() ? blocks.remove(key) : blocks.put(key, state);
        if (old == state) {
            return false;
        }
        version++;
        BlockEntity be = blockEntities.get(key);
        if (be != null && be.getType().isValid(state)) {
            be.setBlockState(state);
        } else {
            blockEntities.remove(key);
            if (state.getBlock() instanceof EntityBlock block) {
                BlockEntity made = block.newBlockEntity(pos.immutable(), state);
                if (made != null) {
                    setBlockEntity(made);
                }
            }
        }
        return true;
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return blockEntities.get(pos.asLong());
    }

    @Override
    public void setBlockEntity(BlockEntity be) {
        be.setLevel(this);
        blockEntities.put(be.getBlockPos().asLong(), be);
    }

    @Override
    public void removeBlockEntity(BlockPos pos) {
        blockEntities.remove(pos.asLong());
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return 15;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return 15;
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return host.getShade(direction, shade);
    }

    @Override
    public Holder<Biome> getBiome(BlockPos pos) {
        return biome;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public boolean isLoaded(BlockPos pos) {
        return true;
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return true;
    }

    @Override
    public ChunkSource getChunkSource() {
        return chunks;
    }

    @Override
    public void sendBlockUpdated(BlockPos pos, BlockState from, BlockState to, int flags) {
        version++;
    }

    @Override
    public void playSeededSound(@Nullable Player player, double x, double y, double z, Holder<SoundEvent> sound,
                                SoundSource source, float volume, float pitch, long seed) {
        play(sound.value(), volume, pitch);
    }

    @Override
    public void playLocalSound(double x, double y, double z, SoundEvent sound, SoundSource source, float volume,
                               float pitch, boolean delayed) {
        play(sound, volume, pitch);
    }

    @Override
    public void playLocalSound(Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch) {
        play(sound, volume, pitch);
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        if (audible) {
            StageSound.start(sound.getLocation(), volume, pitch, false);
        }
    }

    @Override
    public void playSeededSound(@Nullable Player player, Entity entity, Holder<SoundEvent> sound, SoundSource source,
                                float volume, float pitch, long seed) {
        play(sound.value(), volume, pitch);
    }

    @Override
    public String gatherChunkSourceStats() {
        return "";
    }

    @Nullable
    @Override
    public Entity getEntity(int id) {
        return null;
    }

    @Override
    public TickRateManager tickRateManager() {
        return host.tickRateManager();
    }

    @Nullable
    @Override
    public MapItemSavedData getMapData(MapId id) {
        return null;
    }

    @Override
    public void setMapData(MapId id, MapItemSavedData data) {
    }

    @Override
    public MapId getFreeMapId() {
        return new MapId(0);
    }

    @Override
    public void destroyBlockProgress(int breaker, BlockPos pos, int progress) {
    }

    @Override
    public Scoreboard getScoreboard() {
        return host.getScoreboard();
    }

    @Override
    public RecipeManager getRecipeManager() {
        return host.getRecipeManager();
    }

    @Override
    protected LevelEntityGetter<Entity> getEntities() {
        return entities;
    }

    @Override
    public PotionBrewing potionBrewing() {
        return host.potionBrewing();
    }

    @Override
    public void setDayTimeFraction(float fraction) {
    }

    @Override
    public float getDayTimeFraction() {
        return 0;
    }

    @Override
    public float getDayTimePerTick() {
        return -1;
    }

    @Override
    public void setDayTimePerTick(float perTick) {
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 at, GameEvent.Context context) {
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return host.enabledFeatures();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    private final class Chunks extends ChunkSource {
        private EmptyLevelChunk empty;
        private LevelLightEngine light;

        @Override
        public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
            if (empty == null) {
                empty = new EmptyLevelChunk(StageLevel.this, new ChunkPos(0, 0), biome);
            }
            return empty;
        }

        @Override
        public void tick(BooleanSupplier hasTime, boolean tickChunks) {
        }

        @Override
        public String gatherStats() {
            return "";
        }

        @Override
        public int getLoadedChunksCount() {
            return 0;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            if (light == null) {
                light = new LevelLightEngine(this, false, false);
            }
            return light;
        }

        @Override
        public Level getLevel() {
            return StageLevel.this;
        }
    }
}
