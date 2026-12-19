// java-only: 含 luajava 的标准 Globals 工厂入口
package org.luajvm.bind;

import org.luajvm.LuaStandard;
import org.luajvm.core.Globals;

/**
 * 标准 Globals 工厂（含 luajava 宿主扩展库），转发到装配层 {@link LuaStandard}（{@code linit.c}）。
 * Java 特有：C 无对应。
 */
public final class Platform {
    private Platform() {
    }

    /** 等价 {@link LuaStandard#standardGlobalsWithJava()}。 */
    public static Globals standardGlobals() {
        return LuaStandard.standardGlobalsWithJava();
    }
}
