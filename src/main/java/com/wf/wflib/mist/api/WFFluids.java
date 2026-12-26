package com.wf.wflib.mist.api;

import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import com.wf.wflib.core.api.WFLib;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import com.wf.wflib.platform.ids.Ids;


public final class WFFluids {

    public static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, WFLib.MODID);
    public static final DeferredRegister<Fluid> FLUIDS =
            DeferredRegister.create(Registries.FLUID, WFLib.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, WFLib.MODID);

    //Phosgene
    public static final DeferredHolder<FluidType, FluidType> PHOSGENE_TYPE =
            FLUID_TYPES.register("phosgene", () -> new GasFluidType(0xCFE0C0));
    // Mustard gas
    public static final DeferredHolder<FluidType, FluidType> MUSTARD_GAS_TYPE =
            FLUID_TYPES.register("mustard_gas", () -> new GasFluidType(0xB8A038));
    public static final DeferredHolder<FluidType, FluidType> KEROSENE_TYPE =
            FLUID_TYPES.register("kerosene", KeroseneFluidType::new);
    // Glyphid acid
    public static final DeferredHolder<FluidType, FluidType> GLYPHID_ACID_TYPE =
            FLUID_TYPES.register("glyphid_acid", () -> new GasFluidType(0x8CD836));    public static final DeferredHolder<Fluid, BaseFlowingFluid> PHOSGENE =
            FLUIDS.register("phosgene", () -> new BaseFlowingFluid.Source(WFFluids.PHOSGENE_PROPS));

    private WFFluids() {
    }

    public static void register(IEventBus modBus) {
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
        ITEMS.register(modBus);
    }    public static final DeferredHolder<Fluid, BaseFlowingFluid>FLOWING_PHOSGENE =
            FLUIDS.register("flowing_phosgene", () -> new BaseFlowingFluid.Flowing(WFFluids.PHOSGENE_PROPS));

    public static class GasFluidType extends FluidType {

        private final int tint;

        public GasFluidType(int rgb) {
            super(FluidType.Properties.create()
                    .density(-2)
                    .viscosity(1)
                    .temperature(300)
                    .canSwim(false)
                    .canDrown(false)
                    .canExtinguish(false)
                    .fallDistanceModifier(0F)
                    .canPushEntity(false)
                    .supportsBoating(false)
                    .lightLevel(0));
            this.tint = rgb;
        }

        public int tint() {
            return tint;
        }
    }

    public static class KeroseneFluidType extends FluidType {

        public static final int TINT = 0xC8A64B; // amber

        public KeroseneFluidType() {
            super(FluidType.Properties.create()
                    .density(800)
                    .viscosity(1200)
                    .temperature(300)
                    .canSwim(true)
                    .canDrown(true));
        }
    }    public static final BaseFlowingFluid.Properties PHOSGENE_PROPS =
            new BaseFlowingFluid.Properties(PHOSGENE_TYPE, PHOSGENE, FLOWING_PHOSGENE);

    public static final DeferredHolder<Fluid, BaseFlowingFluid>MUSTARD_GAS =
            FLUIDS.register("mustard_gas", () -> new BaseFlowingFluid.Source(WFFluids.MUSTARD_GAS_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid>FLOWING_MUSTARD_GAS =
            FLUIDS.register("flowing_mustard_gas", () -> new BaseFlowingFluid.Flowing(WFFluids.MUSTARD_GAS_PROPS));
    public static final BaseFlowingFluid.Properties MUSTARD_GAS_PROPS =
            new BaseFlowingFluid.Properties(MUSTARD_GAS_TYPE, MUSTARD_GAS, FLOWING_MUSTARD_GAS);

    public static final DeferredHolder<Fluid, BaseFlowingFluid> GLYPHID_ACID =
            FLUIDS.register("glyphid_acid", () -> new BaseFlowingFluid.Source(WFFluids.GLYPHID_ACID_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_GLYPHID_ACID =
            FLUIDS.register("flowing_glyphid_acid", () -> new BaseFlowingFluid.Flowing(WFFluids.GLYPHID_ACID_PROPS));
    public static final BaseFlowingFluid.Properties GLYPHID_ACID_PROPS =
            new BaseFlowingFluid.Properties(GLYPHID_ACID_TYPE, GLYPHID_ACID, FLOWING_GLYPHID_ACID);

    /** Screening smoke: harmless; colour per cloud ({@code MistEntity} tint). */
    public static final DeferredHolder<FluidType, FluidType> SMOKE_TYPE =
            FLUID_TYPES.register("smoke", () -> new GasFluidType(0xD8D8D8));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> SMOKE =
            FLUIDS.register("smoke", () -> new BaseFlowingFluid.Source(WFFluids.SMOKE_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_SMOKE =
            FLUIDS.register("flowing_smoke", () -> new BaseFlowingFluid.Flowing(WFFluids.SMOKE_PROPS));
    public static final BaseFlowingFluid.Properties SMOKE_PROPS =
            new BaseFlowingFluid.Properties(SMOKE_TYPE, SMOKE, FLOWING_SMOKE);

    /** Riot-control irritant (CS / CN): incapacitates, no damage. */
    public static final DeferredHolder<FluidType, FluidType> TEAR_GAS_TYPE =
            FLUID_TYPES.register("tear_gas", () -> new GasFluidType(0xE4E4D0));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> TEAR_GAS =
            FLUIDS.register("tear_gas", () -> new BaseFlowingFluid.Source(WFFluids.TEAR_GAS_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_TEAR_GAS =
            FLUIDS.register("flowing_tear_gas", () -> new BaseFlowingFluid.Flowing(WFFluids.TEAR_GAS_PROPS));
    public static final BaseFlowingFluid.Properties TEAR_GAS_PROPS =
            new BaseFlowingFluid.Properties(TEAR_GAS_TYPE, TEAR_GAS, FLOWING_TEAR_GAS);

    /** Nerve agent (GB) vapour. */
    public static final DeferredHolder<FluidType, FluidType> SARIN_TYPE =
            FLUID_TYPES.register("sarin", () -> new GasFluidType(0xD6E2E0));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> SARIN =
            FLUIDS.register("sarin", () -> new BaseFlowingFluid.Source(WFFluids.SARIN_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_SARIN =
            FLUIDS.register("flowing_sarin", () -> new BaseFlowingFluid.Flowing(WFFluids.SARIN_PROPS));
    public static final BaseFlowingFluid.Properties SARIN_PROPS =
            new BaseFlowingFluid.Properties(SARIN_TYPE, SARIN, FLOWING_SARIN);

    public static final DeferredHolder<Fluid, BaseFlowingFluid>KEROSENE =
            FLUIDS.register("kerosene", () -> new BaseFlowingFluid.Source(WFFluids.KEROSENE_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid>FLOWING_KEROSENE =
            FLUIDS.register("flowing_kerosene", () -> new BaseFlowingFluid.Flowing(WFFluids.KEROSENE_PROPS));
    public static final DeferredHolder<Item, Item> KEROSENE_BUCKET =
            ITEMS.register("kerosene_bucket", () -> new BucketItem(KEROSENE.get(),
                    new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
    public static final BaseFlowingFluid.Properties KEROSENE_PROPS =
            new BaseFlowingFluid.Properties(KEROSENE_TYPE, KEROSENE, FLOWING_KEROSENE).bucket(KEROSENE_BUCKET);


    /** Defoliant concentrate; tint doubles as the spray colour. */
    public static class DefoliantFluidType extends FluidType {

        public static final int TINT = 0xFFD98A1F;

        public DefoliantFluidType() {
            super(FluidType.Properties.create()
                    .density(1100)
                    .viscosity(1500)
                    .temperature(300)
                    .canSwim(true)
                    .canDrown(true));
        }

        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new IClientFluidTypeExtensions() {
                @Override
                public int getTintColor() {
                    return TINT;
                }

                @Override
                public ResourceLocation getStillTexture() {
                    return Ids.withDefaultNamespace("block/water_still");
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return Ids.withDefaultNamespace("block/water_flow");
                }
            });
        }
    }

    public static final DeferredHolder<FluidType, FluidType> AGENT_ORANGE_TYPE =
            FLUID_TYPES.register("agent_orange", DefoliantFluidType::new);
    public static final DeferredHolder<Fluid, BaseFlowingFluid> AGENT_ORANGE =
            FLUIDS.register("agent_orange", () -> new BaseFlowingFluid.Source(WFFluids.AGENT_ORANGE_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_AGENT_ORANGE =
            FLUIDS.register("flowing_agent_orange", () -> new BaseFlowingFluid.Flowing(WFFluids.AGENT_ORANGE_PROPS));
    public static final DeferredHolder<Item, Item> AGENT_ORANGE_BUCKET =
            ITEMS.register("agent_orange_bucket", () -> new BucketItem(AGENT_ORANGE.get(),
                    new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
    public static final BaseFlowingFluid.Properties AGENT_ORANGE_PROPS =
            new BaseFlowingFluid.Properties(AGENT_ORANGE_TYPE, AGENT_ORANGE, FLOWING_AGENT_ORANGE)
                    .bucket(AGENT_ORANGE_BUCKET);

    /** Gelled incendiary; tint doubles as the spray colour. */
    public static class NapalmFluidType extends FluidType {

        public static final int TINT = 0xFF8A5A2B;

        public NapalmFluidType() {
            super(FluidType.Properties.create()
                    .density(900)
                    .viscosity(6000)
                    .temperature(300)
                    .canSwim(true)
                    .canDrown(true));
        }

        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new IClientFluidTypeExtensions() {
                @Override
                public int getTintColor() {
                    return TINT;
                }

                @Override
                public ResourceLocation getStillTexture() {
                    return Ids.withDefaultNamespace("block/water_still");
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return Ids.withDefaultNamespace("block/water_flow");
                }
            });
        }
    }

    public static final DeferredHolder<FluidType, FluidType> NAPALM_TYPE =
            FLUID_TYPES.register("napalm", NapalmFluidType::new);
    public static final DeferredHolder<Fluid, BaseFlowingFluid> NAPALM =
            FLUIDS.register("napalm", () -> new BaseFlowingFluid.Source(WFFluids.NAPALM_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_NAPALM =
            FLUIDS.register("flowing_napalm", () -> new BaseFlowingFluid.Flowing(WFFluids.NAPALM_PROPS));
    public static final DeferredHolder<Item, Item> NAPALM_BUCKET =
            ITEMS.register("napalm_bucket", () -> new BucketItem(NAPALM.get(),
                    new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));
    public static final BaseFlowingFluid.Properties NAPALM_PROPS =
            new BaseFlowingFluid.Properties(NAPALM_TYPE, NAPALM, FLOWING_NAPALM).bucket(NAPALM_BUCKET);

    /** Extinguisher foam. */
    public static class FoamFluidType extends FluidType {

        public FoamFluidType() {
            super(FluidType.Properties.create().density(100).viscosity(4000).canExtinguish(true));
        }

        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new IClientFluidTypeExtensions() {
                @Override
                public ResourceLocation getStillTexture() {
                    return Ids.of("wflib", "block/fire_foam");
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return Ids.of("wflib", "block/fire_foam");
                }
            });
        }
    }

    public static final DeferredHolder<FluidType, FluidType> FOAM_TYPE =
            FLUID_TYPES.register("fire_foam", FoamFluidType::new);
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FOAM =
            FLUIDS.register("fire_foam", () -> new BaseFlowingFluid.Source(WFFluids.FOAM_PROPS));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_FOAM =
            FLUIDS.register("flowing_fire_foam", () -> new BaseFlowingFluid.Flowing(WFFluids.FOAM_PROPS));
    public static final BaseFlowingFluid.Properties FOAM_PROPS =
            new BaseFlowingFluid.Properties(FOAM_TYPE, FOAM, FLOWING_FOAM);

}
