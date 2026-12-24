package mcexecfixtures;

import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.lang.reflect.AccessFlag;
import java.security.ProtectionDomain;
import java.util.*;

/**
 * Test instrumentation. Each method named in `WATCHED` still does what it did, but `Watch` hears of the call first and of its
 * result after. `RandomSource.create()` and `createThreadLocalInstance()` ask `Watch` too, so that entities draw repeatable numbers.
 */
public final class WatchAgent implements ClassFileTransformer {
    static final ClassDesc OBJECT = ConstantDescs.CD_Object, WATCH = ClassDesc.of("mcexecfixtures.Watch"), RANDOM = ClassDesc.of("net.minecraft.util.RandomSource");
    /** What is watched in every entity class. */
    static final Set<String> ENTITY = Set.of("addTag", "removeTag", "load", "kill", "lookAt", "forceSetRotation", "startRiding", "stopRiding", "hurtServer",
        "addEffect", "removeEffect", "removeAllEffects", "giveExperiencePoints", "giveExperienceLevels", "setExperiencePoints", "setExperienceLevels",
        "finalizeSpawn", "swing", "setCamera", "addPostEffect", "removePostEffect", "clearPostEffects", "openDialog", "setRespawnPosition", "setGameMode", "sendSystemMessage", "sendChatMessage", "teleportTo", "awardRecipes", "resetRecipes", "pick");
    static final Map<String, Set<String>> OTHERS = Map.ofEntries(
        Map.entry("net/minecraft/world/level/block/entity/BlockEntity", Set.of("loadWithComponents", "loadCustomOnly", "setComponents")),
        Map.entry("net/minecraft/world/entity/player/Inventory", Set.of("add", "clearOrCountMatchingItems")),
        Map.entry("net/minecraft/world/item/ItemStack", Set.of("enchant")),
        Map.entry("net/minecraft/world/entity/ai/attributes/AttributeInstance", Set.of("setBaseValue", "addPermanentModifier", "removeModifier")),
        Map.entry("net/minecraft/world/entity/ai/attributes/AttributeMap", Set.of("resetBaseValue")),
        Map.entry("net/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity", Set.of("canPlaceItem")),
        Map.entry("net/minecraft/world/level/storage/loot/LootTable", Set.of("getRandomItems")),
        Map.entry("net/minecraft/server/commands/item/ItemCommands", Set.of("lambda$applyModifier$0")),
        Map.entry("net/minecraft/server/PlayerAdvancements", Set.of("flushDirty")),
        Map.entry("net/minecraft/server/commands/AdvancementCommands", Set.of("getAdvancements")),
        Map.entry("net/minecraft/server/commands/AdvancementCommands$Action$1", Set.of("perform", "performCriterion")),
        Map.entry("net/minecraft/server/commands/AdvancementCommands$Action$2", Set.of("perform", "performCriterion")),
        Map.entry("net/minecraft/world/level/border/WorldBorder", Set.of("setCenter", "setSize", "lerpSizeBetween", "setDamagePerBlock", "setSafeZone", "setWarningBlocks", "setWarningTime")),
        Map.entry("net/minecraft/world/clock/ServerClockManager", Set.of("setTotalTicks", "moveToTimeMarker", "addTicks", "setPaused", "setRate")),
        Map.entry("net/minecraft/server/rcon/RconConsoleSource", Set.of("sendSystemMessage")),
        Map.entry("net/minecraft/world/level/BaseCommandBlock$CloseableCommandBlockSource", Set.of("sendSystemMessage")),
        Map.entry("net/minecraft/server/players/PlayerList", Set.of("broadcastChatMessage", "op", "deop", "reloadWhiteList")),
        Map.entry("net/minecraft/server/players/StoredUserList", Set.of("add", "remove")),
        Map.entry("net/minecraft/server/ServerTickRateManager", Set.of("setFrozen", "stepGameIfPaused", "stopStepping", "stopSprinting", "requestGameToSprint", "setTickRate")),
        Map.entry("net/minecraft/server/waypoints/ServerWaypointManager", Set.of("trackWaypoint")),
        Map.entry("net/minecraft/server/commands/SpreadPlayersCommand", Set.of("spreadPositions", "setPlayerPositions")),
        Map.entry("net/minecraft/world/level/block/entity/TestInstanceBlockEntity", Set.of("set", "setRunning", "setSuccess", "setErrorMessage", "markError", "resetTest", "placeStructure", "encaseStructure", "removeBarriers")),
        Map.entry("net/minecraft/world/level/block/entity/TestBlockEntity", Set.of("trigger", "reset")),
        Map.entry("net/minecraft/gametest/framework/GameTestInfo", Set.of("succeed")),
        Map.entry("net/minecraft/gametest/framework/StructureUtils", Set.of("clearSpaceForStructure")),
        Map.entry("net/minecraft/gametest/framework/TestEnvironmentDefinition$Timelines", Set.of("setup", "teardown")),
        Map.entry("net/minecraft/world/level/block/Block", Set.of("updateFromNeighbourShapes")));

    public static void premain(String args, Instrumentation i) { i.addTransformer(new WatchAgent()); }

    /** Classes without a name that are the slots of something. */
    static final Set<String> SLOTS = Set.of("net/minecraft/world/Container$1", "net/minecraft/world/entity/vehicle/ContainerEntity$1", "net/minecraft/world/entity/player/Player$1", "net/minecraft/world/entity/player/Player$2", "net/minecraft/world/entity/animal/equine/AbstractChestedHorse$1");

    static Set<String> watched(String name) {
        if (OTHERS.containsKey(name)) return OTHERS.get(name);
        if (name.contains("/loot/providers/number/ints/")) return Set.of("getIntUnsafe");
        if (name.contains("/loot/providers/number/floats/")) return Set.of("getFloatUnsafe");
        if (name.contains("/loot/predicates/")) return Set.of("test");
        if (name.contains("SlotAccess$") || SLOTS.contains(name)) return Set.of("set");
        if (name.startsWith("net/minecraft/world/entity/") || name.equals("net/minecraft/server/level/ServerPlayer")) return ENTITY;
        return Set.of();
    }

    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        if (name == null || !name.startsWith("net/minecraft/")) return null;
        try {
            if (name.equals("net/minecraft/util/RandomSource")) return random(in);
            if (name.equals("net/minecraft/gametest/framework/GameTestBatchFactory")) return grouped(in);
            if (name.equals("net/minecraft/gametest/framework/FailedTestTracker")) return linked(in);
            Set<String> stubs = name.equals(RECORDER) ? Set.of("start") : STUBS.get(name);
            if (stubs == null && name.startsWith("net/minecraft/world/level/levelgen/feature/")) stubs = Set.of("place");
            if (stubs != null) { byte[] r = stub(in, stubs); return r; }
            Set<String> want = watched(name);
            return want.isEmpty() ? null : wrap(in, want);
        } catch (Throwable t) { t.printStackTrace(); return null; }
    }

    /** What builds and seeks in a real world: `WorldRig` answers in their place, so that the commands around can be seen. */
    static final Map<String, Set<String>> STUBS = Map.of(
        "net/minecraft/world/level/levelgen/structure/pools/JigsawPlacement", Set.of("generateJigsaw"),
        "net/minecraft/world/level/levelgen/structure/Structure", Set.of("generate"),
        "net/minecraft/world/level/levelgen/structure/StructureStart", Set.of("placeInChunk", "getBoundingBox"),
        "net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate", Set.of("placeInWorld"),
        "net/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager", Set.of("get"),
        "net/minecraft/world/level/levelgen/RandomState", Set.of("createClimateSampler"),
        "net/minecraft/world/level/block/entity/StructureBlockEntity", Set.of("createRandom"),
        "net/minecraft/world/level/chunk/ChunkGenerator", Set.of("findNearestMapStructure"),
        "net/minecraft/world/entity/ai/village/poi/PoiManager", Set.of("findClosestWithType", "findAll"),
        "net/minecraft/util/Util", Set.of("nonCriticalIoPool", "getFilenameFormattedDateTime"));
    /** Flight Recorder can't be started: bmc has none. */
    static final String RECORDER = "net/minecraft/util/profiling/jfr/JfrProfiler";
    static byte[] stub(byte[] in, Set<String> names) {
        ClassFile cf = ClassFile.of();
        ClassModel model = cf.parse(in);
        java.util.function.Predicate<MethodModel> want = m -> names.contains(m.methodName().stringValue()) && m.code().isPresent() && !m.flags().has(AccessFlag.SYNTHETIC)
            && (!m.methodName().equalsString("place") || m.methodTypeSymbol().parameterCount() == 4 && m.methodTypeSymbol().parameterType(1).displayName().equals("ChunkGenerator"));
        if (model.flags().has(AccessFlag.INTERFACE) || model.methods().stream().noneMatch(want)) return null;
        return cf.transformClass(model, (cb, e) -> {
            if (!(e instanceof MethodModel m) || !want.test(m)) { cb.with(e); return; }
            MethodTypeDesc type = m.methodTypeSymbol();
            boolean alone = m.flags().has(AccessFlag.STATIC);
            cb.withMethod(m.methodName().stringValue(), type, m.flags().flagsMask(), mb -> mb.withCode(b -> {
                b.ldc(m.methodName().stringValue());
                if (alone) b.aconst_null(); else b.aload(0);
                b.loadConstant(type.parameterCount()).anewarray(OBJECT);
                for (int i = 0; i < type.parameterCount(); i++) {
                    b.dup().loadConstant(i);
                    b.loadLocal(TypeKind.from(type.parameterType(i)), b.parameterSlot(i));
                    box(b, type.parameterType(i));
                    b.aastore();
                }
                b.invokestatic(ClassDesc.of("mcexecfixtures.WorldRig"), "answer", MethodTypeDesc.of(OBJECT, ConstantDescs.CD_String, OBJECT, OBJECT.arrayType()));
                ClassDesc r = type.returnType();
                if (r.equals(ConstantDescs.CD_void)) { b.pop(); b.return_(); }
                else if (r.equals(ConstantDescs.CD_boolean)) { b.checkcast(ConstantDescs.CD_Boolean); b.invokevirtual(ConstantDescs.CD_Boolean, "booleanValue", MethodTypeDesc.of(ConstantDescs.CD_boolean)); b.ireturn(); }
                else { b.checkcast(r); b.areturn(); }
            }));
        });
    }

    /** Batches come in the order in which they are first met, not in that of a hash map whose keys hash by their address. */
    static byte[] grouped(byte[] in) {
        ClassFile cf = ClassFile.of();
        return cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies((b, e) -> {
            if (e instanceof java.lang.classfile.instruction.InvokeInstruction i && i.name().equalsString("groupingBy")) b.invokestatic(WATCH, "grouping", i.typeSymbol());
            else b.with(e);
        }));
    }

    /** Failed tests keep the order in which they failed, for the same reason. */
    static byte[] linked(byte[] in) {
        ClassFile cf = ClassFile.of();
        ClassDesc to = ClassDesc.of("java.util.LinkedHashSet");
        return cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies((b, e) -> {
            if (e instanceof java.lang.classfile.instruction.NewObjectInstruction n && n.className().asInternalName().equals("java/util/HashSet")) b.new_(to);
            else if (e instanceof java.lang.classfile.instruction.InvokeInstruction i && i.owner().asInternalName().equals("java/util/HashSet") && i.name().equalsString("<init>")) b.invokespecial(to, "<init>", i.typeSymbol());
            else b.with(e);
        }));
    }

    static byte[] random(byte[] in) {
        ClassFile cf = ClassFile.of();
        return cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies(
            m -> (m.methodName().equalsString("create") || m.methodName().equalsString("createThreadLocalInstance")) && m.methodType().stringValue().startsWith("()"),
            CodeTransform.ofStateful(() -> new CodeTransform() {
                @Override public void atStart(CodeBuilder b) { b.invokestatic(WATCH, "random", MethodTypeDesc.of(RANDOM)).areturn(); }
                @Override public void accept(CodeBuilder b, CodeElement e) {}
            })));
    }

    static boolean wanted(MethodModel m, Set<String> names) {
        return names.contains(m.methodName().stringValue()) && (!m.flags().has(AccessFlag.STATIC) || m.methodName().stringValue().startsWith("spread") || m.methodName().equalsString("clearSpaceForStructure") || m.methodName().stringValue().startsWith("setPlayerPos") || m.methodName().stringValue().startsWith("updateFrom") || m.methodName().stringValue().equals("getAdvancements") || m.methodName().stringValue().startsWith("lambda$applyModifier")) && m.code().isPresent() && (!m.flags().has(AccessFlag.SYNTHETIC) || m.methodName().stringValue().startsWith("lambda$applyModifier"));
    }

    static byte[] wrap(byte[] in, Set<String> names) {
        ClassFile cf = ClassFile.of();
        ClassModel model = cf.parse(in);
        if (model.flags().has(AccessFlag.INTERFACE) || model.methods().stream().noneMatch(m -> wanted(m, names))) return null;
        ClassDesc self = model.thisClass().asSymbol();
        boolean throwing = names.contains("getIntUnsafe") || names.contains("getFloatUnsafe");
        return cf.transformClass(model, (cb, e) -> {
            if (!(e instanceof MethodModel m) || !wanted(m, names)) { cb.with(e); return; }
            String name = m.methodName().stringValue(), real = name + "$real";
            MethodTypeDesc type = m.methodTypeSymbol();
            boolean alone = m.flags().has(AccessFlag.STATIC);
            cb.withMethod(real, type, ClassFile.ACC_PRIVATE | (alone ? ClassFile.ACC_STATIC : 0), mb -> { for (MethodElement x : m) if (x instanceof CodeModel) mb.with(x); });
            cb.withMethod(name, type, m.flags().flagsMask(), mb -> mb.withCode(b -> {
                b.ldc(name);
                if (alone) b.aconst_null(); else b.aload(0);
                b.loadConstant(type.parameterCount()).anewarray(OBJECT);
                for (int i = 0; i < type.parameterCount(); i++) {
                    b.dup().loadConstant(i);
                    b.loadLocal(TypeKind.from(type.parameterType(i)), b.parameterSlot(i));
                    box(b, type.parameterType(i));
                    b.aastore();
                }
                b.invokestatic(WATCH, "before", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String, OBJECT, OBJECT.arrayType()));
                if (!alone) b.aload(0);
                for (int i = 0; i < type.parameterCount(); i++) b.loadLocal(TypeKind.from(type.parameterType(i)), b.parameterSlot(i));
                if (throwing) {
                    // What it throws is told as well.
                    int r = b.allocateLocal(TypeKind.from(type.returnType())), x = b.allocateLocal(TypeKind.REFERENCE);
                    b.pop().pop();
                    b.trying(t -> { t.aload(0); t.aload(1); t.invokespecial(self, real, type); t.storeLocal(TypeKind.from(type.returnType()), r); },
                        c -> c.catching(ClassDesc.of("java.lang.ArithmeticException"), t -> { t.astore(x); t.aload(x); t.invokestatic(WATCH, "threw", MethodTypeDesc.of(ConstantDescs.CD_void, ClassDesc.of("java.lang.ArithmeticException"))); t.aload(x); t.athrow(); }));
                    b.loadLocal(TypeKind.from(type.returnType()), r);
                } else if (alone) b.invokestatic(self, real, type); else b.invokespecial(self, real, type);
                ClassDesc r = type.returnType();
                if (r.equals(ConstantDescs.CD_void)) b.aconst_null();
                else {
                    if (TypeKind.from(r).slotSize() == 2) b.dup2(); else b.dup();
                    box(b, r);
                }
                b.invokestatic(WATCH, "after", MethodTypeDesc.of(ConstantDescs.CD_void, OBJECT));
                b.return_(TypeKind.from(r));
            }));
        });
    }

    static void box(CodeBuilder b, ClassDesc t) {
        if (!t.isPrimitive()) return;
        ClassDesc to = switch (t.descriptorString()) {
            case "Z" -> ConstantDescs.CD_Boolean; case "B" -> ConstantDescs.CD_Byte; case "C" -> ConstantDescs.CD_Character; case "S" -> ConstantDescs.CD_Short;
            case "I" -> ConstantDescs.CD_Integer; case "J" -> ConstantDescs.CD_Long; case "F" -> ConstantDescs.CD_Float; default -> ConstantDescs.CD_Double;
        };
        b.invokestatic(to, "valueOf", MethodTypeDesc.of(to, t));
    }
}
