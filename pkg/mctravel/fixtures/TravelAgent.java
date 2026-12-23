package mcentityfixtures;

import java.lang.classfile.*;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;

/**
 * Test instrumentation. Random sources get repeatable seeds, and the recorder hears where riders sit and where they stand when they
 * get off: that is mcentity's part, which the replay takes from the recording.
 */
public final class TravelAgent implements ClassFileTransformer {
    static final ClassDesc TRAVEL = ClassDesc.of("mcentityfixtures.TravelLevel"), ENTITY = ClassDesc.of("net.minecraft.world.entity.Entity");
    public static void premain(String args, Instrumentation i) { i.addTransformer(new TravelAgent()); }
    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        ClassFile cf = ClassFile.of();
        if ("net/minecraft/util/RandomSource".equals(name)) {
            ClassDesc self = ClassDesc.of("net.minecraft.util.RandomSource");
            return cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies(
                m -> m.methodType().stringValue().startsWith("()") && (m.methodName().equalsString("create") || m.methodName().equalsString("createThreadLocalInstance")),
                CodeTransform.ofStateful(() -> new CodeTransform() {
                    @Override public void atStart(CodeBuilder b) {
                        b.invokestatic(TRAVEL, "source", MethodTypeDesc.of(self)).areturn();
                    }
                    @Override public void accept(CodeBuilder b, CodeElement e) {}
                })));
        }
        if (!"net/minecraft/world/entity/Entity".equals(name)) return null;
        ClassModel m = cf.parse(in);
        return cf.transformClass(m, (cb, ce) -> {
            if (ce instanceof MethodModel mm && mm.code().isPresent()) {
                String n = mm.methodName().stringValue(), t = mm.methodType().stringValue();
                if (n.equals("dismountTo")) {
                    cb.transformMethod(mm, MethodTransform.transformingCode(new CodeTransform() {
                        @Override public void atStart(CodeBuilder b) {
                            b.aload(0).dload(1).dload(3).dload(5).invokestatic(TRAVEL, "gotOff", MethodTypeDesc.of(ConstantDescs.CD_void, ENTITY, ConstantDescs.CD_double, ConstantDescs.CD_double, ConstantDescs.CD_double));
                        }
                        @Override public void accept(CodeBuilder b, CodeElement e) { b.with(e); }
                    }));
                    return;
                }
                boolean one = n.equals("positionRider") && t.equals("(Lnet/minecraft/world/entity/Entity;)V"), all = n.equals("teleportPassengers");
                if (one || all) {
                    cb.transformMethod(mm, MethodTransform.transformingCode((b, e) -> {
                        if (e instanceof ReturnInstruction) b.aload(one ? 1 : 0).invokestatic(TRAVEL, one ? "seated" : "ridersSeated", MethodTypeDesc.of(ConstantDescs.CD_void, ENTITY));
                        b.with(e);
                    }));
                    return;
                }
            }
            cb.with(ce);
        });
    }
}
