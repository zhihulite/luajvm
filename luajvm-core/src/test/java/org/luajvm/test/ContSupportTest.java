// java-only: 检查 Continuation 开关、模块导出和实际启用状态。
package org.luajvm.test;

import org.luajvm.core.ContSupport;

/**
 * 验证 Continuation 模式的启用状态与基本功能。
 */
public class ContSupportTest {
    public static void main(String[] args) {
        String flag = System.getProperty("luajvm.cont");
        boolean exported = Object.class.getModule().isExported("jdk.internal.vm", ContSupport.class.getModule());
        boolean supported = ContSupport.SUPPORTED;
        String mode = args[0];
        boolean valid = switch (mode) {
            case "off" -> flag == null && !exported && !supported;
            case "no-export" -> "true".equals(flag) && !exported && !supported;
            case "on" -> "true".equals(flag) && exported && supported;
            default -> throw new IllegalArgumentException(mode);
        };
        String state = mode + ": luajvm.cont=" + flag + ", exported=" + exported + ", supported=" + supported;
        if (!valid) {
            throw new AssertionError(state);
        }
        System.out.println("ContSupportTest OK " + state);
    }
}
