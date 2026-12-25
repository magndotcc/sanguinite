package mcentityfixtures;

import java.lang.classfile.*;
import java.lang.classfile.instruction.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.stream.*;

/**
 * Test instrumentation: two sets of points of interest are walked in the order of hashes that differ from run to run
 * (those of registry entries). Here in the order things came into them, so that a recording repeats.
 */
public final class OrderAgent implements ClassFileTransformer {
    static final ClassDesc MAP = ClassDesc.of("java.util.HashMap"), LINKED = ClassDesc.of("java.util.LinkedHashMap");

    /** In place of `Collectors.toSet()`. */
    public static Collector<Object, ?, Set<Object>> inOrder() { return Collectors.toCollection(LinkedHashSet::new); }

    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        boolean sections = "net/minecraft/world/entity/ai/village/poi/PoiSection".equals(name), search = "net/minecraft/world/entity/ai/behavior/AcquirePoi".equals(name);
        // What a spear held out hits is mcuse's to test.
        if ("net/minecraft/world/item/component/KineticWeapon".equals(name)) {
            ClassFile f = ClassFile.of();
            return f.transformClass(f.parse(in), ClassTransform.transformingMethodBodies(m -> m.methodName().equalsString("damageEntities"), CodeTransform.ofStateful(() -> new CodeTransform() {
                @Override public void atStart(CodeBuilder b) { b.return_(); }
                @Override public void accept(CodeBuilder b, CodeElement e) {}
            })));
        }
        if (!sections && !search) return null;
        ClassFile cf = ClassFile.of();
        int[] changed = {0};
        byte[] out = cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies((CodeBuilder b, CodeElement e) -> {
            if (sections && e instanceof NewObjectInstruction n && n.className().asSymbol().equals(MAP)) { b.new_(LINKED); changed[0]++; }
            else if (sections && e instanceof InvokeInstruction i && i.owner().asSymbol().equals(MAP) && i.name().equalsString("<init>")) b.invokespecial(LINKED, "<init>", i.typeSymbol());
            else if (search && e instanceof InvokeInstruction i && i.name().equalsString("toSet")) { b.invokestatic(ClassDesc.of("mcentityfixtures.OrderAgent"), "inOrder", i.typeSymbol()); changed[0]++; }
            else b.with(e);
        }));
        if (changed[0] == 0) System.err.println("OrderAgent changed nothing in " + name);
        return out;
    }
}
