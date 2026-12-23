package mcspawnfixtures;

import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;

/** Test instrumentation: whether it is Halloween is up to the system property `rig.halloween`. */
public final class DayAgent implements ClassFileTransformer {
    public static void premain(String args, Instrumentation i) { i.addTransformer(new DayAgent()); }
    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        if (!"net/minecraft/util/SpecialDates".equals(name)) return null;
        ClassFile cf = ClassFile.of();
        return cf.transformClass(cf.parse(in), ClassTransform.transformingMethodBodies(
            m -> m.methodName().equalsString("isHalloween"),
            CodeTransform.ofStateful(() -> new CodeTransform() {
                @Override public void atStart(CodeBuilder b) {
                    b.loadConstant("rig.halloween").invokestatic(ClassDesc.of("java.lang.Boolean"), "getBoolean", MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_String)).ireturn();
                }
                @Override public void accept(CodeBuilder b, CodeElement e) {}
            })));
    }
}
