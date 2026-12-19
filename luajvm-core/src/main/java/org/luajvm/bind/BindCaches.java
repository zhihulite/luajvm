// java-only: 绑定层缓存分层判据
package org.luajvm.bind;

/**
 * ClassLoader 可回收性判据与分层缓存表的公共设施。
 *
 * <p>判据被三处共享（Coercion 的双层适配器表、JavaClass 的共享方法/内部类索引、
 * JavaMethod/JavaConstructor 的进程级包装表），单独成类避免"判据住在其中一个消费方、
 * 其余两方反向引用"的错位。
 */
final class BindCaches {
    private BindCaches() {
    }

    /**
     * 本引擎自身所在的 loader，与 {@link #SYSTEM_LOADER} 一起构成"与进程同寿"判据。
     * 取值一次并缓存：{@code getClassLoader()} 与 {@code getSystemClassLoader()} 都在
     * 热路径上被反复问到。
     */
    private static final ClassLoader ENGINE_LOADER = engineLoader();
    private static final ClassLoader SYSTEM_LOADER = systemLoader();
    /** {@code -Dluajvm.bindloadercache=false} 关闭本缓存，退回逐次判定。 */
    private static final boolean ENGINE_LOADER_CACHE =
            System.getProperty("luajvm.bindloadercache") == null
                    || Boolean.parseBoolean(System.getProperty("luajvm.bindloadercache"));

    private static ClassLoader engineLoader() {
        try {
            return BindCaches.class.getClassLoader();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ClassLoader systemLoader() {
        try {
            return ClassLoader.getSystemClassLoader();
        } catch (Throwable ignored) {
            // 受限环境（无 system loader）时退化为只看引擎 loader 父链
            return null;
        }
    }

    /**
     * java-only：该类的 {@code ClassLoader} 是否与进程同生命周期（故强引用无害）。
     * {@code null} = bootstrap；判据是 cl 出现在引擎自身的 loader
     * （{@code BindCaches.class.getClassLoader()}）或 {@code ClassLoader.getSystemClassLoader()}
     * 的父链上。Android 上两者是不同的 PathClassLoader，缺一不可；自定义子 loader 不在父链上，
     * 判 false、可回收。不调 {@code getPlatformClassLoader()}：Android 没有该运行时方法。
     * {@code -Dluajvm.bindloadercache=false} 时只看 system loader 父链。
     */
    static boolean cacheable(Class<?> c) {
        ClassLoader cl = c.getClassLoader();
        if (cl == null) return true;
        if (ENGINE_LOADER_CACHE) {
            for (ClassLoader l = ENGINE_LOADER; l != null; l = l.getParent()) {
                if (cl == l) return true;
            }
        }
        for (ClassLoader l = SYSTEM_LOADER; l != null; l = l.getParent()) {
            if (cl == l) return true;
        }
        return false;
    }
}
