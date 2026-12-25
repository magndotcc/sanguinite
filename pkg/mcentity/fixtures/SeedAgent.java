package mcentityfixtures;

import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;

/** Test instrumentation: `RandomSource.create()` asks `Seeds`, so entity constructors draw repeatable numbers. */
public final class SeedAgent implements ClassFileTransformer {
    public static void premain(String args, Instrumentation i) { i.addTransformer(new SeedAgent()); }
    @Override public byte[] transform(ClassLoader l, String name, Class<?> c, ProtectionDomain d, byte[] in) {
        // Charging with a spear is `mcuse`'s part: here it hits nobody. What new mobs hold is enchanted by the server: here it stays plain.
        // What a lead does is `mcuse`'s part: in drawn scenes it only says who holds whom.
        if ("net/minecraft/world/entity/Leashable".equals(name)) {
            ClassFile f = ClassFile.of();
            return f.transformClass(f.parse(in), ClassTransform.transformingMethodBodies(m -> m.methodName().equalsString("tickLeash"),
                CodeTransform.ofStateful(() -> new CodeTransform() {
                    @Override public void atStart(CodeBuilder b) {
                        b.getstatic(ClassDesc.of("mcentityfixtures.Rig"), "drawn", ConstantDescs.CD_boolean).ifThen(t -> t.return_());
                    }
                    @Override public void accept(CodeBuilder b, CodeElement e) { b.with(e); }
                })));
        }
        String idle = "net/minecraft/world/item/component/KineticWeapon".equals(name) ? "damageEntities"
            : "net/minecraft/world/item/enchantment/EnchantmentHelper".equals(name) ? "enchantItemFromProvider" : null;
        if (idle != null) {
            ClassFile f = ClassFile.of();
            return f.transformClass(f.parse(in), ClassTransform.transformingMethodBodies(m -> m.methodName().equalsString(idle),
                CodeTransform.ofStateful(() -> new CodeTransform() {
                    @Override public void atStart(CodeBuilder b) { b.return_(); }
                    @Override public void accept(CodeBuilder b, CodeElement e) {}
                })));
        }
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
