package com.wf.wflib.build.gametest;

import com.wf.wflib.build.BlueprintLibrary;
import com.wf.wflib.build.ConstructionPlan;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.BuildJobs;
import com.wf.wflib.build.api.WorkBase;
import com.wf.wflib.build.api.WorkBases;
import com.wf.wflib.build.api.WorkPlan;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.drone.api.DroneContent;
import com.wf.wflib.drone.api.DroneEntity;
import com.wf.wflib.drone.api.DroneMission;
import com.wf.wflib.drone.api.DronePadBlockEntity;
import com.wf.wflib.work.api.WorkData;
import com.wf.wflib.work.api.WorkJob;
import com.wf.wflib.work.api.WorkStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

@PrefixGameTestTemplate(false)
public class BuildGameTest {

    private static final int HEIGHT = 40;

    private static Map<BlockPos, BlockState> house() {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 4, 3, 4)) {
            boolean edge = pos.getX() == 0 || pos.getX() == 4 || pos.getZ() == 0 || pos.getZ() == 4;
            if (pos.getY() == 0 || pos.getY() == 3) {
                out.put(pos.immutable(), Blocks.OAK_PLANKS.defaultBlockState());
            } else if (edge) {
                out.put(pos.immutable(), Blocks.COBBLESTONE.defaultBlockState());
            }
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        out.put(new BlockPos(2, 1, 0), door);
        out.put(new BlockPos(2, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        out.put(new BlockPos(1, 1, 2), bed);
        out.put(new BlockPos(1, 1, 3), bed.setValue(BedBlock.PART, BedPart.HEAD));
        out.put(new BlockPos(3, 2, 3), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST));
        out.put(new BlockPos(0, 2, 2), Blocks.GLASS.defaultBlockState());
        out.put(new BlockPos(2, 3, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        return out;
    }

    private static Blueprint write(GameTestHelper helper, String name, Map<BlockPos, BlockState> cells) {
        ListTag palette = new ListTag();
        ListTag blocks = new ListTag();
        List<BlockState> states = cells.values().stream().distinct().toList();
        states.forEach(state -> palette.add(NbtUtils.writeBlockState(state)));
        cells.forEach((pos, state) -> {
            CompoundTag one = new CompoundTag();
            one.put("pos", ints(pos.getX(), pos.getY(), pos.getZ()));
            one.putInt("state", states.indexOf(state));
            blocks.add(one);
        });
        CompoundTag root = new CompoundTag();
        root.put("size", ints(5, 4, 5));
        root.put("palette", palette);
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        NbtUtils.addCurrentDataVersion(root);
        Path file = BlueprintLibrary.directory(helper.getLevel().getServer()).resolve(name + ".nbt");
        try {
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(root, file);
            return BlueprintLibrary.load(helper.getLevel().getServer(), name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (com.wf.wflib.build.api.BlueprintFormat.BlueprintException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ListTag ints(int... values) {
        ListTag out = new ListTag();
        for (int value : values) {
            out.add(IntTag.valueOf(value));
        }
        return out;
    }

    private static List<ItemStack> materials(WorkPlan plan) {
        List<ItemStack> out = new ArrayList<>();
        plan.bill().forEach((item, count) -> {
            for (int left = count; left > 0; left -= item.getDefaultMaxStackSize()) {
                out.add(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
            }
        });
        return out;
    }

    private static void check(GameTestHelper helper, Map<BlockPos, BlockState> house, BlockPos origin, WorkJob job) {
        helper.assertTrue(job.over() && job.queue().blocked() == 0, job.progress() + " blocked " + IntStream.range(0, job.queue().size())
                .filter(i -> job.queue().statusOf(i) == WorkStatus.BLOCKED).mapToObj(i -> job.queue().order(i).at().subtract(origin).toShortString()).toList() + " " + helper.getLevel().getEntitiesOfClass(DroneEntity.class, new AABB(origin).inflate(80))
                .stream().map(d -> d.flight().getDroneState() + " at " + d.position().subtract(Vec3.atLowerCornerOf(origin)) + " " + d.orders().assignment()
                        + " to " + d.route().getDestination()).toList());
        house.forEach((pos, state) -> {
            BlockState there = helper.getLevel().getBlockState(origin.offset(pos));
            helper.assertTrue(there.equals(state), "at " + pos.toShortString() + " " + there + " not " + state + ", " + job.progress());
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", timeoutTicks = 6000)
    public static void padDronesBuildABlueprint(GameTestHelper helper) {
        Map<BlockPos, BlockState> house = house();
        Blueprint blueprint = write(helper, "gametest_pad_house", house);
        BlockPos origin = helper.absolutePos(new BlockPos(1, HEIGHT, 1));
        WorkPlan plan = ConstructionPlan.of(blueprint, origin);
        BlockPos at = origin.offset(9, 0, 2);
        helper.getLevel().setBlock(at, DroneContent.DRONE_PAD.get().defaultBlockState(), Block.UPDATE_ALL);
        DronePadBlockEntity pad = (DronePadBlockEntity) helper.getLevel().getBlockEntity(at);
        List<ItemStack> materials = materials(plan);
        for (int i = 0; i < materials.size(); i++) {
            pad.cargoItems().set(i, materials.get(i));
        }
        WorkJob job = BuildJobs.construct(helper.getLevel(), plan, "gametest_pad_house", pad.stationCode(helper.getLevel()), null);
        WorkData.get(helper.getLevel()).add(job);
        DroneMission mission = new DroneMission();
        mission.count = 4;
        mission.cruiseAltitude = 8;
        mission.destination = Vec3.atCenterOf(job.centre());
        mission.jobId = job.id();
        DroneMission.Result result = mission.dispatch(helper.getLevel(), Vec3.atCenterOf(at).add(0, 1, 0), null);
        helper.assertTrue(result.ok(), "refused: " + result.error());
        helper.succeedWhen(() -> check(helper, house, origin, job));
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", timeoutTicks = 6000)
    public static void aMovingBasesDronesBuildABlueprintAndComeHome(GameTestHelper helper) {
        Map<BlockPos, BlockState> house = house();
        Blueprint blueprint = write(helper, "gametest_base_house", house);
        BlockPos origin = helper.absolutePos(new BlockPos(1, HEIGHT + 30, 1));
        WorkPlan plan = ConstructionPlan.of(blueprint, origin);
        SimpleContainer store = new SimpleContainer(27);
        materials(plan).forEach(store::addItem);
        WorkJob job = BuildJobs.construct(helper.getLevel(), plan, "gametest_base_house", null, null);
        WorkData.get(helper.getLevel()).add(job);
        long start = helper.getLevel().getGameTime();
        List<UUID> home = new ArrayList<>();
        WorkBase base = new WorkBase() {
            private final UUID id = UUID.randomUUID();

            @Override
            public UUID id() {
                return id;
            }

            @Override
            public Vec3 pad() {
                return Vec3.atCenterOf(origin).add(9 + Math.min(6, (helper.getLevel().getGameTime() - start) * 0.01), 0, 2);
            }

            @Override
            public List<? extends Container> stores() {
                return List.of(store);
            }

            @Override
            public boolean takes(WorkJob other) {
                return other == job;
            }

            @Override
            public void home(UUID drone) {
                home.add(drone);
            }
        };
        WorkBases.put(base);
        for (int i = 0; i < 3; i++) {
            WorkBases.launch(helper.getLevel(), base, job, 8);
        }
        helper.succeedWhen(() -> {
            check(helper, house, origin, job);
            helper.assertTrue(home.size() == 3 && WorkBases.drones(helper.getLevel(), base.id()).isEmpty(), "home: " + home.size());
            helper.assertTrue(store.isEmpty(), "left over: " + store);
            WorkBases.remove(base.id());
        });
    }
}
