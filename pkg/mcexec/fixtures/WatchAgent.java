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
        "finalizeSpawn", "swing", "setCamera", "addPostEffect", "removePostEffect", "clearPostEffects", "openDialog", "setRespawnPosition", "setGameMode", "sendSystemMessage", "sendChatMessage", "teleportTo", "awardRecipes", "resetRecipes");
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
        Map.entry("net/minecraft/server/players/PlayerList", Set.of("broadcastChatMessage", "op", "deop", "reloadWhiteList")),
        Map.entry("net/minecraft/server/players/StoredUserList", Set.of("add", "remove")),
        Map.entry("net/minecraft/server/ServerTickRateManager", Set.of("setFrozen", "stepGameIfPaused", "stopStepping", "stopSprinting", "requestGameToSprint", "setTickRate")),
        Map.entry("net/minecraft/server/waypoints/ServerWaypointManager", Set.of("trackWaypoint")),
        Map.entry("net/minecraft/server/commands/SpreadPlayersCommand", Set.of("spreadPositions", "setPlayerPositions")),
        Map.entry("net/minecraft/world/level/block/Block", Set.of("updateFromNeighbourShapes")));

    public static void premain(String args, Instrumentation i) { i.addTransformer(new WatchAgent()); }

    /** Classes without a name that are the slots of something. */
    static final Set<String> SLOTS = Set.of("net/minecraft/world/Container$1", "net/minecraft/world/entity/vehicle/ContainerEntity$1", "net/minecraft/world/entity/player/Player$1", "net/minecraft/world/entity/player/Player$2", "net/minecraft/world/entity/animal/equine/AbstractChestedHorse$1");

    static Set<String> watched(String name) {
        if (OTHERS.containsKey(name)) return OTHERS.get(name);
        if (name.contains("SlotAccess$") || SLOTS.contains(name)) return Set.of("set");
        if (name.startsWith("net/minecraft/world/entity/") || name.equals("net/minecraft/server/level/ServerPlayer")) return ENTITY;
        return Set.of();
    }

    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        if (name == null || !name.startsWith("net/minecraft/")) return null;
        try {
            if (name.equals("net/minecraft/util/RandomSource")) return random(in);
            Set<String> want = watched(name);
            return want.isEmpty() ? null : wrap(in, want);
        } catch (Throwable t) { t.printStackTrace(); return null; }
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
        return names.contains(m.methodName().stringValue()) && (!m.flags().has(AccessFlag.STATIC) || m.methodName().stringValue().startsWith("spread") || m.methodName().stringValue().startsWith("setPlayerPos") || m.methodName().stringValue().startsWith("updateFrom") || m.methodName().stringValue().equals("getAdvancements") || m.methodName().stringValue().startsWith("lambda$applyModifier")) && m.code().isPresent() && (!m.flags().has(AccessFlag.SYNTHETIC) || m.methodName().stringValue().startsWith("lambda$applyModifier"));
    }

    static byte[] wrap(byte[] in, Set<String> names) {
        ClassFile cf = ClassFile.of();
        ClassModel model = cf.parse(in);
        if (model.flags().has(AccessFlag.INTERFACE) || model.methods().stream().noneMatch(m -> wanted(m, names))) return null;
        ClassDesc self = model.thisClass().asSymbol();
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
                if (alone) b.invokestatic(self, real, type); else b.invokespecial(self, real, type);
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
