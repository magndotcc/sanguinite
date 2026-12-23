import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;

/**
 * More for `Sim`: `call` asks single functions that the game calls from elsewhere (falling blocks, lightning, buckets,
 * dispensers), and `scene` plays built machines: portals, golems, piston doors, repeater chains, clocks, water.
 */
final class Extra {
    static final int CALL = 20, SCENE = 21;
    static final BlockPos C = Sim.C;

    /** Which functions fit this block; the numbers are read by `extra_tests.blood`. */
    static List<Integer> fitting(BlockState s) {
        Block b = s.getBlock();
        List<Integer> o = new ArrayList<>(List.of(0, 3));
        if (b instanceof BucketPickup) o.add(1);
        if (s.isAir()) o.add(2);
        if (b instanceof CampfireBlock) o.add(4);
        if (b instanceof SculkSensorBlock) o.add(5);
        if (b instanceof LecternBlock) o.addAll(List.of(6, 7));
        if (b instanceof LayeredCauldronBlock) o.add(8);
        if (b instanceof LightningRodBlock) o.add(9);
        if (b instanceof Fallable) o.addAll(List.of(10, 11));
        if (b instanceof AnvilBlock) o.add(12);
        if (b instanceof SelectableSlotContainer) o.add(13);
        o.add(14);
        if (b instanceof LiquidBlockContainer) o.add(15);
        if (b instanceof RespawnAnchorBlock && s.getValue(RespawnAnchorBlock.CHARGE) < 4) o.add(16);
        if (b == Blocks.CAULDRON || b == Blocks.WATER_CAULDRON) o.add(17);
        if (b instanceof ShelfBlock) o.add(18);
        if (b instanceof ChestBlock) o.add(21);
        o.addAll(List.of(22, 24));
        if (b instanceof SculkVeinBlock) o.addAll(List.of(23, 23, 23));
        if (b instanceof BaseFireBlock || b instanceof CampfireBlock) o.add(25);
        return o;
    }

    static boolean call(Sim.Case c, BlockState now, Random r) {
        Rig.SimLevel l = c.l;
        List<Integer> fit = fitting(now);
        // Two answers fit every block; do not ask only for those where there are others.
        int k = fit.get(r.nextInt(4) == 0 ? r.nextInt(fit.size()) : fit.size() - 1 - r.nextInt(Math.max(1, fit.size() - 2)));
        c.args[0] = k;
        Acts.Hand h = Acts.hand(l);
        switch (k) {
            case 0 -> {
                h.correct = r.nextBoolean();
                c.args[1] = h.correct ? 1 : 0;
                c.go();
                // A bare hand works at speed 1.
                float hard = now.getDestroySpeed(l, C);
                c.result(Float.floatToRawIntBits(hard == -1.0F ? 0.0F : 1.0F / hard / (h.correct ? 30 : 100)));
                Optional<Float> f = new net.minecraft.world.level.ExplosionDamageCalculator().getBlockExplosionResistance(null, l, C, now, now.getFluidState());
                c.result(Float.floatToRawIntBits(f.orElse(-1.0F)));
            }
            case 1 -> {
                h.creative = r.nextBoolean();
                c.args[1] = h.creative ? 1 : 0;
                c.go();
                ItemStack got = ((BucketPickup) now.getBlock()).pickupBlock(h, l, C, now);
                c.result(got.is(Items.WATER_BUCKET) ? 1 : got.is(Items.LAVA_BUCKET) ? 2 : got.is(Items.POWDER_SNOW_BUCKET) ? 3 : 0);
            }
            case 2 -> {
                Direction d = Sim.DIRS[r.nextInt(6)];
                c.args[1] = d.ordinal();
                c.go();
                c.result(Block.getId(BaseFireBlock.getState(l, C)));
                c.result(BaseFireBlock.canBePlacedAt(l, C, d) ? 1 : 0);
            }
            case 3 -> {
                Direction d = Sim.DIRS[r.nextInt(6)], e = Sim.DIRS[r.nextInt(6)];
                boolean may = r.nextBoolean();
                c.args[1] = d.ordinal();
                c.args[2] = e.ordinal();
                c.args[3] = may ? 1 : 0;
                c.go();
                c.result(PistonBaseBlock.isPushable(now, l, C, d, may, e) ? 1 : 0);
            }
            case 4 -> {
                int up = 1 + r.nextInt(6);
                c.args[1] = up;
                for (int i = 2; i < up; i++) if (r.nextInt(3) == 0) c.put(C.above(i), Sim.state(Sim.all.get(r.nextInt(Sim.all.size())), r));
                c.go();
                c.result(CampfireBlock.isSmokeyPos(l, C.above(up)) ? 1 : 0);
            }
            case 5 -> {
                c.args[1] = r.nextInt(16);
                c.args[2] = 1 + r.nextInt(15);
                c.go();
                ((SculkSensorBlock) now.getBlock()).activate(null, l, C, now, c.args[1], c.args[2]);
            }
            case 6 -> {
                c.go();
                LecternBlock.signalPageChange(l, C, now);
            }
            case 7 -> {
                boolean book = r.nextBoolean();
                c.args[1] = book ? 1 : 0;
                c.go();
                LecternBlock.resetBookState(null, l, C, now, book);
            }
            case 8 -> {
                c.go();
                LayeredCauldronBlock.lowerFillLevel(now, l, C);
            }
            case 9 -> {
                c.go();
                ((LightningRodBlock) now.getBlock()).onLightningStrike(now, l, C);
            }
            case 10, 11 -> {
                FallingBlockEntity e = (FallingBlockEntity) EntityTypes.FALLING_BLOCK.create(l, EntitySpawnReason.COMMAND);
                Rig.put(FallingBlockEntity.class, e, "blockState", now);
                e.setPos(8.5, 64, 8.5);
                boolean quiet = r.nextInt(3) == 0;
                e.setSilent(quiet);
                BlockState old = r.nextBoolean() ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                c.args[1] = quiet ? 1 : 0;
                c.args[2] = Block.getId(old);
                c.go();
                if (k == 10) ((Fallable) now.getBlock()).onLand(l, C, now, old, e);
                else ((Fallable) now.getBlock()).onBrokenAfterFall(l, C, e);
            }
            case 12 -> {
                c.go();
                BlockState s = AnvilBlock.damage(now);
                c.result(s == null ? 0 : Block.getId(s));
            }
            case 13 -> {
                BlockHitResult hit = Acts.click(c, r, h);
                c.args[0] = k;
                c.go();
                OptionalInt slot = ((SelectableSlotContainer) now.getBlock()).getHitSlot(hit, now.getValue(BlockStateProperties.HORIZONTAL_FACING));
                c.result(slot.orElse(-1));
            }
            case 14 -> {
                c.go();
                c.result(CampfireBlock.canLight(now) || CandleBlock.canLight(now) || CandleCakeBlock.canLight(now) ? 1 : 0);
            }
            case 15 -> {
                int amount = r.nextInt(9);
                FluidState f = amount == 0 ? Fluids.WATER.getSource() : Fluids.WATER.getFlowing(amount);
                c.args[1] = amount;
                c.go();
                c.result(((LiquidBlockContainer) now.getBlock()).placeLiquid(l, C, now, f) ? 1 : 0);
            }
            case 16 -> {
                c.go();
                RespawnAnchorBlock.charge(null, l, C, now);
            }
            case 17 -> {
                boolean fill = r.nextBoolean();
                h.held = fill ? PotionContents.createItemStack(Items.POTION, Potions.WATER) : new ItemStack(Items.GLASS_BOTTLE);
                c.args[1] = fill ? 1 : 0;
                BlockHitResult hit = new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(C), Direction.UP, C, false);
                c.go();
                InteractionResult done = now.useItemOn(h.held, l, h, InteractionHand.MAIN_HAND, hit);
                c.result(done instanceof InteractionResult.Success ? 1 : 0);
            }
            case 21 -> {
                // Something over this half or the next one, now and then.
                BlockState[] lids = {Blocks.STONE.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Blocks.AIR.defaultBlockState(), Blocks.OAK_SLAB.defaultBlockState()};
                Direction to = ChestBlock.getConnectedDirection(now);
                c.put(C.above(), lids[r.nextInt(4)]);
                if (r.nextInt(4) != 0) c.put(C.relative(to), now.setValue(ChestBlock.TYPE, now.getValue(ChestBlock.TYPE).getOpposite()));
                c.put(C.relative(to).above(), lids[r.nextInt(4)]);
                if (!Sim.intact(c)) return false;
                c.go();
                c.result(((ChestBlock) now.getBlock()).combine(now, l, C, false).apply(new DoubleBlockCombiner.Combiner<net.minecraft.world.level.block.entity.ChestBlockEntity, Integer>() {
                    public Integer acceptDouble(net.minecraft.world.level.block.entity.ChestBlockEntity a, net.minecraft.world.level.block.entity.ChestBlockEntity b) { return 0; }
                    public Integer acceptSingle(net.minecraft.world.level.block.entity.ChestBlockEntity a) { return 0; }
                    public Integer acceptNone() { return 1; }
                }));
            }
            case 22 -> {
                boolean lava = r.nextBoolean();
                c.args[1] = lava ? 1 : 0;
                c.go();
                c.result(((net.minecraft.world.item.BucketItem) (lava ? Items.LAVA_BUCKET : Items.WATER_BUCKET)).emptyContents(null, l, C, null) ? 1 : 0);
            }
            case 23 -> {
                boolean same = r.nextBoolean();
                c.args[1] = same ? 1 : 0;
                c.go();
                SculkVeinBlock vein = (SculkVeinBlock) now.getBlock();
                c.result((int) (same ? vein.getSameSpaceSpreader() : vein.getSpreader()).spreadAll(now, l, C, false));
            }
            case 24 -> {
                c.go();
                c.result(now.requiresCorrectToolForDrops() ? 0 : 1);
            }
            case 25 -> {
                c.go();
                try {
                    var f = (now.getBlock() instanceof CampfireBlock ? CampfireBlock.class : BaseFireBlock.class).getDeclaredField("fireDamage");
                    f.setAccessible(true);
                    c.result(Float.floatToRawIntBits(((Number) f.get(now.getBlock())).floatValue()));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
            case 18 -> {
                c.go();
                var row = ((ShelfBlock) now.getBlock()).getAllBlocksConnectedTo(l, C);
                c.result(row.size());
                if (!row.isEmpty()) {
                    c.result(row.getFirst().getX());
                    c.result(row.getFirst().getZ());
                }
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- scenes

    /** What is done to the block in the middle, with which arguments. */
    interface Deed {
        void run(Sim.Case c, BlockState now);
    }

    static final List<String> NAMES = new ArrayList<>();
    static final List<Sim.Case> DONE = new ArrayList<>();
    static final List<Integer> OPS = new ArrayList<>();

    static void scene(String name, int op, int ticks, Consumer<Sim.Case> build, Deed deed) {
        for (int mode = 0; mode < 2; mode++) {
            Sim.Case c = new Sim.Case();
            c.env.experiments = mode == 1;
            c.begin(name.hashCode() * 31L + mode);
            build.accept(c);
            if (!Sim.intact(c)) throw new IllegalStateException("scene " + name + " does not stand");
            BlockState now = c.l.getBlockState(C);
            c.center = now.getBlock();
            try {
                deed.run(c, now);
                for (int i = 0; i < ticks; i++) c.l.gameTick();
            } catch (RuntimeException | ExceptionInInitializerError t) {
                Sim.failed(now.getBlock(), t);
                continue;
            }
            c.args[7] = ticks;
            c.l.logging = false;
            NAMES.add(name + (mode == 1 ? " (experimental)" : ""));
            OPS.add(op);
            DONE.add(c);
        }
    }

    static Deed set(BlockState s) {
        return (c, now) -> {
            c.args[0] = Block.getId(s);
            c.args[1] = 3;
            c.go();
            c.result(c.l.setBlock(C, s, 3, 512) ? 1 : 0);
        };
    }

    static Deed destroy() {
        return (c, now) -> {
            c.args[0] = 1;
            c.go();
            c.result(c.l.destroyBlock(C, true, null, 512) ? 1 : 0);
        };
    }

    /** An empty hand, as `USE` in `Acts`. */
    static Deed press() {
        return (c, now) -> {
            Acts.Hand h = Acts.hand(c.l);
            BlockHitResult hit = Acts.click(c, new Random(5), h);
            c.go();
            InteractionResult first = now.useItemOn(h.held, c.l, h, InteractionHand.MAIN_HAND, hit);
            c.result(Acts.code(first));
            if (first instanceof InteractionResult.TryEmptyHandInteraction) c.result(Acts.code(now.useWithoutItem(c.l, h, hit)));
            Acts.spent(c, h, Items.AIR);
        };
    }

    static Deed eye() {
        return (c, now) -> {
            Acts.Hand h = Acts.hand(c.l);
            h.held = Acts.stack(Items.ENDER_EYE);
            BlockHitResult hit = Acts.click(c, new Random(6), h);
            h.creative = false;
            c.args[5] &= ~2;
            c.go();
            c.result(Acts.code(h.held.getItem().useOn(new net.minecraft.world.item.context.UseOnContext(h, InteractionHand.MAIN_HAND, hit))));
            Acts.spent(c, h, Items.ENDER_EYE);
        };
    }

    static Block named(String s) { return BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(s)); }

    static BlockState of(Block b) { return b.defaultBlockState(); }

    static void floor(Sim.Case c, int y, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) c.put(new BlockPos(x, y, z), of(Blocks.STONE));
    }

    /** The eye portal's ring around a middle; `skip` stays without an eye. */
    static void ring(Sim.Case c, BlockPos mid, BlockPos skip, BlockPos wrong) {
        for (int i = -1; i <= 1; i++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = mid.relative(d, 2).relative(d.getClockWise(), i);
                BlockState s = of(Blocks.END_PORTAL_FRAME).setValue(EndPortalFrameBlock.HAS_EYE, !p.equals(skip)).setValue(EndPortalFrameBlock.FACING, p.equals(wrong) ? d : d.getOpposite());
                c.put(p, s);
            }
        }
    }

    /** Puts letters in rows into the plane of `ahead` and `up`, so that the cell `hx`, `hy` lies in the middle, which stays free when `open`. */
    static void figure(Sim.Case c, Direction ahead, Direction up, String[] rows, int hx, int hy, boolean open, java.util.Map<Character, BlockState> of) {
        var right = ahead.getUnitVec3i().cross(up.getUnitVec3i());
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                BlockPos p = C.relative(up, hy - y).offset(right.getX() * (x - hx), right.getY() * (x - hx), right.getZ() * (x - hx));
                BlockState s = of.get(rows[y].charAt(x));
                if (s != null && !(open && p.equals(C))) c.put(p, s);
            }
        }
    }

    static void scenes() {
        for (int i = -1; i <= 1; i++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos mid = C.relative(d.getClockWise(), -i).relative(d, -2);
                scene("end portal, last eye " + d + " " + i, Acts.ITEM, 1, c -> ring(c, mid, C, null), eye());
                scene("end portal, one frame turned " + d + " " + i, Acts.ITEM, 1, c -> ring(c, mid, C, mid.relative(d.getOpposite(), 2)), eye());
            }
        }
        var body = java.util.Map.of('s', of(Blocks.SNOW_BLOCK), 'i', of(Blocks.IRON_BLOCK), 'w', of(named("waxed_exposed_copper")), 'S', of(Blocks.SOUL_SAND), 'E', of(Blocks.SOUL_SOIL), 'h', of(Blocks.WITHER_SKELETON_SKULL));
        for (Direction ahead : Direction.values()) {
            for (Direction up : Direction.values()) {
                if (up.getAxis() == ahead.getAxis()) continue;
                String way = " " + ahead + " " + up;
                scene("snow golem" + way, Sim.SET, 1, c -> figure(c, ahead, up, new String[] {"^", "s", "s"}, 0, 0, true, body), set(of(Blocks.CARVED_PUMPKIN)));
                scene("iron golem" + way, Sim.SET, 1, c -> figure(c, ahead, up, new String[] {" ^ ", "iii", " i "}, 1, 0, true, body), set(of(Blocks.JACK_O_LANTERN)));
                scene("copper golem" + way, Sim.SET, 1, c -> figure(c, ahead, up, new String[] {"^", "w"}, 0, 0, true, body), set(of(Blocks.CARVED_PUMPKIN).setValue(CarvedPumpkinBlock.FACING, Direction.EAST)));
                for (int k = 0; k < 3; k++) {
                    int at = k;
                    scene("wither" + way + " " + k, CALL, 1, c -> figure(c, ahead, up, new String[] {"hhh", "SES", " S "}, at, 0, false, body), (c, now) -> {
                        c.args[0] = 19;
                        c.go();
                        WitherSkullBlock.checkSpawn(c.l, C);
                    });
                }
                scene("wither body" + way, CALL, 0, c -> figure(c, ahead, up, new String[] {"   ", "SES", " S "}, 1, 0, true, body), (c, now) -> {
                    c.args[0] = 20;
                    c.go();
                    c.result(WitherSkullBlock.canSpawnMob(c.l, C, new ItemStack(Items.WITHER_SKELETON_SKULL)) ? 1 : 0);
                });
            }
        }
        for (Direction.Axis axis : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
            for (int w = 1; w <= 5; w++) {
                for (int h = 2; h <= 5; h++) {
                    int wide = w, high = h, x0 = w / 2;
                    Consumer<Sim.Case> frame = c -> {
                        for (int x = -1; x <= wide; x++) {
                            for (int y = -1; y <= high; y++) {
                                if (x >= 0 && x < wide && y >= 0 && y < high) continue;
                                c.put(axis == Direction.Axis.X ? C.offset(x - x0, y, 0) : C.offset(0, y, x - x0), of(Blocks.OBSIDIAN));
                            }
                        }
                    };
                    scene("nether portal " + axis + " " + w + "x" + h, Sim.SET, 1, frame, set(of(Blocks.FIRE)));
                    scene("nether portal broken " + axis + " " + w + "x" + h, Sim.DESTROY, 1, c -> {
                        frame.accept(c);
                        for (int x = 0; x < wide; x++) for (int y = 0; y < high; y++) c.put(axis == Direction.Axis.X ? C.offset(x - x0, y, 0) : C.offset(0, y, x - x0), of(Blocks.NETHER_PORTAL).setValue(NetherPortalBlock.AXIS, axis));
                    }, destroy());
                }
            }
        }
        // A button over a powered block, wire to both sides, and a piston at each end: the door shuts and opens again.
        for (Block piston : new Block[] {Blocks.STICKY_PISTON, Blocks.PISTON}) {
            for (Block load : new Block[] {Blocks.STONE, Blocks.SLIME_BLOCK, Blocks.HONEY_BLOCK, Blocks.GLASS, Blocks.SAND, Blocks.OBSIDIAN, Blocks.CACTUS, Blocks.CHEST, Blocks.OBSERVER, named("white_glazed_terracotta")}) {
                for (Block with : new Block[] {Blocks.STONE_BUTTON, Blocks.OAK_BUTTON, Blocks.LEVER}) {
                    scene("piston door " + piston + load + with, Acts.USE, 40, c -> {
                        door(c, piston, load, with);
                    }, press());
                }
            }
        }
        for (int a = 1; a <= 4; a++) {
            for (int b = 1; b <= 4; b++) {
                int first = a, second = b;
                for (Block with : new Block[] {Blocks.STONE_BUTTON, Blocks.LEVER}) {
                    scene("repeater chain " + a + b + with, Acts.USE, 60, c -> {
                        floor(c, 62, 6, 15, 7, 9);
                        c.put(C.below(), of(Blocks.STONE));
                        c.put(C, of(with).setValue(ButtonBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
                        int[] delay = {first, second, 3, 1};
                        for (int i = 0; i < 4; i++) c.put(new BlockPos(9 + i, 63, 8), of(Blocks.REPEATER).setValue(RepeaterBlock.FACING, Direction.WEST).setValue(RepeaterBlock.DELAY, delay[i]));
                        c.put(new BlockPos(13, 63, 8), of(Blocks.REDSTONE_LAMP));
                    }, press());
                }
            }
        }
        for (int n = 1; n <= 14; n += 2) {
            for (int m = 0; m <= 15; m += 3) {
                int rear = n, side = m;
                for (var mode : net.minecraft.world.level.block.state.properties.ComparatorMode.values()) {
                    scene("comparator " + mode + " " + (16 - n) + " by " + m, Sim.SET, 12, c -> {
                        int x = 9 + rear;
                        floor(c, 63, 7, x + 3, 6, 10);
                        for (int i = 9; i < x; i++) c.put(new BlockPos(i, 64, 8), wire(0));
                        c.put(new BlockPos(x, 64, 8), of(Blocks.COMPARATOR).setValue(ComparatorBlock.FACING, Direction.WEST).setValue(ComparatorBlock.MODE, mode));
                        c.put(new BlockPos(x + 1, 64, 8), wire(0));
                        c.put(new BlockPos(x + 2, 64, 8), of(Blocks.REDSTONE_LAMP));
                        // The side is fed by a line of wire that already carries its power.
                        if (side > 0) {
                            for (int i = 0; i <= 15 - side; i++) {
                                c.put(new BlockPos(x, 63, 9 + i), of(Blocks.STONE));
                                c.put(new BlockPos(x, 64, 9 + i), wire(side + i).setValue(RedstoneWireBlock.NORTH, net.minecraft.world.level.block.state.properties.RedstoneSide.SIDE)
                                    .setValue(RedstoneWireBlock.SOUTH, net.minecraft.world.level.block.state.properties.RedstoneSide.SIDE));
                            }
                            c.put(new BlockPos(x, 64, 9 + 16 - side), of(Blocks.REDSTONE_BLOCK));
                        }
                    }, set(of(Blocks.REDSTONE_BLOCK)));
                }
            }
        }
        for (Direction d : Direction.values()) {
            scene("observer clock " + d, Sim.SET, 40, c -> c.put(C.relative(d), of(Blocks.OBSERVER).setValue(ObserverBlock.FACING, d.getOpposite())), set(of(Blocks.OBSERVER).setValue(ObserverBlock.FACING, d)));
        }
        for (Block f : new Block[] {Blocks.WATER, Blocks.LAVA}) {
            for (int size = 0; size <= 2; size++) {
                int half = size;
                scene("off a ledge " + f + size, Sim.SET, f == Blocks.WATER ? 80 : 160, c -> {
                    floor(c, 63, 8 - half, 8 + half, 8 - half, 8 + half);
                    floor(c, 60, 2, 14, 2, 14);
                    c.put(new BlockPos(8 + half, 64, 8), of(Blocks.TORCH));
                    c.put(new BlockPos(8 - half, 64, 8 + half), of(Blocks.OAK_FENCE));
                }, set(of(f)));
            }
        }
        scene("water taken away", Sim.DESTROY, 60, c -> {
            floor(c, 63, 1, 15, 1, 15);
            c.put(C, of(Blocks.STONE));
            for (int x = 1; x <= 15; x++) for (int z = 1; z <= 15; z++) {
                int far = Math.abs(x - 8) + Math.abs(z - 8);
                if (far > 0 && far < 8) c.put(new BlockPos(x, 64, z), of(Blocks.WATER).setValue(LiquidBlock.LEVEL, far));
            }
        }, destroy());
        scene("sponge in a pool", Sim.SET, 10, c -> {
            for (int x = -5; x <= 5; x++) for (int y = -2; y <= 2; y++) for (int z = -5; z <= 5; z++) {
                if (x == 0 && y == 0 && z == 0) continue;
                c.put(C.offset(x, y, z), x == 2 && z == 0 ? of(Blocks.KELP_PLANT) : x == -2 ? of(Blocks.OAK_SLAB).setValue(SlabBlock.WATERLOGGED, true) : of(Blocks.WATER));
            }
        }, set(of(Blocks.SPONGE)));
        scene("torch clock", Sim.SET, 100, c -> {
            floor(c, 63, 6, 11, 6, 10);
            c.put(C.east(), of(Blocks.STONE));
            c.put(C.east().above(), of(Blocks.REDSTONE_TORCH));
            c.put(C.east().above(2), of(Blocks.STONE));
            c.put(C.east(2), wire(0));
            c.put(C.east().north(), wire(0));
            c.put(C.above(), of(Blocks.STONE));
            c.put(C.above(2), wire(0));
        }, set(wire(0)));
        scene("powered rails", Sim.SET, 4, c -> {
            floor(c, 63, 7, 22, 8, 8);
            for (int x = 9; x <= 22; x++) c.put(new BlockPos(x, 64, 8), of(Blocks.POWERED_RAIL).setValue(PoweredRailBlock.SHAPE, net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST));
        }, set(of(Blocks.REDSTONE_BLOCK)));
        scene("rail bends", Sim.SET, 2, c -> {
            floor(c, 63, 6, 10, 6, 10);
            c.put(C.north(), of(Blocks.RAIL));
            c.put(C.east(), of(Blocks.RAIL));
            c.put(C.south().below(), of(Blocks.RAIL));
        }, set(of(Blocks.RAIL)));
        for (Block tower : new Block[] {Blocks.SCAFFOLDING, Blocks.SUGAR_CANE, Blocks.CACTUS, Blocks.BAMBOO, Blocks.CHORUS_PLANT, Blocks.SAND, Blocks.GRAVEL, Blocks.KELP_PLANT, Blocks.TWISTING_VINES_PLANT, Blocks.BIG_DRIPLEAF_STEM, Blocks.POINTED_DRIPSTONE, Blocks.SNOW}) {
            scene("tower falls " + tower, Sim.DESTROY, 30, c -> {
                c.put(C, of(Blocks.STONE));
                for (int y = 1; y <= 5; y++) c.put(C.above(y), of(tower));
            }, destroy());
        }
        for (Block hung : new Block[] {Blocks.POINTED_DRIPSTONE, Blocks.VINE, Blocks.WEEPING_VINES_PLANT, Blocks.CAVE_VINES_PLANT, Blocks.PALE_HANGING_MOSS}) {
            scene("roof goes " + hung, Sim.DESTROY, 30, c -> {
                c.put(C, of(Blocks.STONE));
                for (int y = 1; y <= 5; y++) {
                    BlockState s = of(hung);
                    if (s.hasProperty(BlockStateProperties.VERTICAL_DIRECTION)) s = s.setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN);
                    if (s.hasProperty(BlockStateProperties.UP)) s = s.setValue(BlockStateProperties.UP, true);
                    c.put(C.below(y), s);
                }
            }, destroy());
        }
        scene("tree felled", Sim.DESTROY, 30, c -> {
            for (int x = -3; x <= 3; x++) for (int y = -1; y <= 2; y++) for (int z = -3; z <= 3; z++) {
                if (x == 0 && y == 0 && z == 0) c.put(C, of(Blocks.OAK_LOG));
                else if (Math.abs(x) + Math.abs(y) + Math.abs(z) <= 6) c.put(C.offset(x, y, z), of(Blocks.OAK_LEAVES).setValue(LeavesBlock.DISTANCE, Math.abs(x) + Math.abs(y) + Math.abs(z)));
            }
        }, destroy());
        for (Block trigger : new Block[] {Blocks.STONE_BUTTON, Blocks.LEVER}) {
            scene("everything powered by " + trigger, Acts.USE, 30, c -> {
                floor(c, 62, 4, 12, 4, 12);
                c.put(C.below(), of(Blocks.STONE));
                c.put(C, of(trigger).setValue(ButtonBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
                for (Direction d : Direction.Plane.HORIZONTAL) for (int i = 1; i <= 3; i++) c.put(C.below().relative(d, i), wire(0));
                c.put(new BlockPos(9, 63, 9), of(Blocks.TNT));
                c.put(new BlockPos(7, 63, 9), of(Blocks.NOTE_BLOCK));
                c.put(new BlockPos(7, 63, 7), of(Blocks.OAK_FENCE_GATE));
                c.put(new BlockPos(9, 63, 7), of(Blocks.IRON_TRAPDOOR));
                c.put(new BlockPos(12, 63, 8), of(Blocks.REDSTONE_LAMP));
                c.put(new BlockPos(4, 63, 8), of(named("copper_bulb")));
                c.put(new BlockPos(8, 63, 12), of(Blocks.BELL));
                c.put(new BlockPos(8, 63, 4), of(Blocks.IRON_DOOR));
                c.put(new BlockPos(8, 64, 4), of(Blocks.IRON_DOOR).setValue(DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            }, press());
        }
        scene("tripwire", Sim.SET, 20, c -> {
            floor(c, 63, 7, 17, 7, 9);
            c.put(C.west(), of(Blocks.STONE));
            c.put(new BlockPos(17, 64, 8), of(Blocks.STONE));
            c.put(new BlockPos(16, 64, 8), of(Blocks.TRIPWIRE_HOOK).setValue(TripWireHookBlock.FACING, Direction.WEST));
            c.put(C, of(Blocks.TRIPWIRE_HOOK).setValue(TripWireHookBlock.FACING, Direction.EAST));
            for (int x = 9; x <= 15; x++) if (x != 12) c.put(new BlockPos(x, 64, 8), of(Blocks.TRIPWIRE));
        }, (c, now) -> {
            BlockState s = of(Blocks.TRIPWIRE_HOOK).setValue(TripWireHookBlock.FACING, Direction.EAST).setValue(TripWireHookBlock.POWERED, true);
            set(s).run(c, now);
        });
    }

    static BlockState wire(int power) { return of(Blocks.REDSTONE_WIRE).setValue(RedstoneWireBlock.POWER, power); }

    static void door(Sim.Case c, Block piston, Block load, Block with) {
        floor(c, 62, 3, 13, 5, 9);
        c.put(C.below(), of(Blocks.STONE));
        c.put(C, of(with).setValue(ButtonBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
        for (int x : new int[] {5, 6, 7, 9, 10, 11}) c.put(new BlockPos(x, 63, 8), wire(0));
        for (int x : new int[] {4, 12}) {
            c.put(new BlockPos(x, 63, 8), of(piston).setValue(PistonBaseBlock.FACING, Direction.NORTH));
            c.put(new BlockPos(x, 63, 7), of(load));
            c.put(new BlockPos(x, 64, 7), of(Blocks.OAK_PLANKS));
            c.put(new BlockPos(x + 1, 63, 7), of(Blocks.POPPY));
        }
        c.put(new BlockPos(12, 63, 5), of(Blocks.IRON_BLOCK));
    }

    private Extra() {
    }
}
