package mcentityfixtures;

import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;

/** Test instrumentation: `RandomSource.create()` asks `Seeds`, so entity constructors draw repeatable numbers. */
public final class SeedAgent implements ClassFileTransformer {
    public static void premain(String args, Instrumentation i) { i.addTransformer(new SeedAgent()); }
    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        if (!"net/minecraft/util/RandomSource".equals(name)) return null;
        ClassDesc self = ClassDesc.of("net.minecraft.util.RandomSource");
        ClassFile cf = ClassFile.of();
        return cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("create") && m.methodType().stringValue().startsWith("()"),
            CodeTransform.ofStateful(() -> new CodeTransform() {
                @Override public void atStart(CodeBuilder b) {
                    b.invokestatic(ClassDesc.of("mcentityfixtures.Seeds"), "make", MethodTypeDesc.of(self)).areturn();
                }
                @Override public void accept(CodeBuilder b, CodeElement e) {}
            })));
    }
}
