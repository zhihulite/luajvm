// java-only: Java构造器反射绑定
package org.luajvm.bind;

import org.luajvm.core.LuaValue;
import org.luajvm.core.Varargs;
import org.luajvm.vm.LuaCall;

import java.lang.reflect.Constructor;

/**
 * 包装 Java 构造器的 LuaValue。
 *
 * <p>Java 特有：C 无对应。参数转换/打分/错误协议见基类 {@link ExecutableBinding}；
 * 构造无 receiver（打分不跳 arg1）且产物须包成 JavaObject。
 */
class JavaConstructor extends ExecutableBinding {
    final Constructor<?> constructor;

    private JavaConstructor(Constructor<?> c) {
        super(c);
        this.constructor = c;
    }

    /**
     * java-only：按 ClassLoader 可回收性分层（语义与理由见
     * {@link ExecutableBinding#EXECUTABLES}）。
     *
     * <p>键 {@code Constructor} 强引用声明类 => 强引用其 loader；表只增不减，
     * 故自定义 loader 的类不得进表，否则永久钉死。值的 {@code constructor} 字段
     * 就是键本身，{@code WeakHashMap} 同样救不了。
     */
    static JavaConstructor forConstructor(Constructor<?> c) {
        boolean cache = BindCaches.cacheable(c.getDeclaringClass());
        if (cache) {
            JavaConstructor hit = (JavaConstructor) EXECUTABLES.get(c);
            if (hit != null) return hit;
        }
        JavaConstructor j = new JavaConstructor(c);
        if (cache) EXECUTABLES.put(c, j);
        return j;
    }

    public static LuaValue forConstructors(JavaConstructor[] array) {
        return new Overload(array);
    }

    @Override
    public Varargs call(Varargs args) {
        return invokeConverted(args);
    }

    @Override
    Varargs invoke(Object[] a) throws Throwable {
        return new JavaObject(InvokeSupport.construct(constructor, a));
    }

    @Override
    public String toJavaString() {
        return "JavaConstructor{\n  " + constructor + "\n}";
    }

    static class Overload extends Overloads<JavaConstructor> {
        private final JavaClass declaringClass;

        public Overload(JavaConstructor[] constructors) {
            this(null, constructors);
        }

        Overload(JavaClass declaringClass, JavaConstructor[] constructors) {
            super(constructors);
            this.declaringClass = declaringClass;
        }

        @Override
        public Varargs call(Varargs args) {
            JavaConstructor best = candidates.length == 1 ? candidates[0] : select(args, "constructor");
            return construct(best, args);
        }

        Varargs construct(JavaConstructor best, Varargs args) {
            Varargs result = InvokeSupport.FAST_CALL
                    ? LuaCall.callJavaBinding(best, args) : LuaCall.callLua(best, args);
            if (result.arg1() instanceof JavaObject instance) instance.javaClass = declaringClass;
            return result;
        }

        @Override
        public String toJavaString() {
            StringBuilder buf = new StringBuilder("JavaConstructor{\n");
            for (JavaConstructor c : candidates)
                buf.append("  ").append(c.constructor).append("\n");
            return buf.append("}").toString();
        }
    }
}
