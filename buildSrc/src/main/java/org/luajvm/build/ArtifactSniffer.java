// 制品级 API 签名核对（luajvm-core-android 的构建工具）：
//   用 Animal Sniffer 检查重写后的 jar 中是否残留超出签名包（如 API 24）的引用，
//   把 error 级消息（"Undefined reference"）收集成文本供构建脚本判定。
package org.luajvm.build;

import org.codehaus.mojo.animal_sniffer.SignatureChecker;
import org.codehaus.mojo.animal_sniffer.logging.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.util.Collections;
import java.util.Set;

/** 对 jar 做签名核对，返回 "Undefined reference" 行（可能多行，以换行分隔）。 */
public final class ArtifactSniffer {

    private ArtifactSniffer() {}

    /**
     * @param signature     签名包文件（如 gummy-bears-api-24 的 .signature）
     * @param jarFile       待检查的 jar
     * @param ignoredPackages 忽略的包前缀集合
     * @return error 级消息，每行一条；构建脚本按 "Undefined reference" 过滤
     */
    public static String check(File signature, File jarFile, Set<String> ignoredPackages) throws Exception {
        StringBuilder errors = new StringBuilder();
        Logger logger = new Logger() {
            @Override public void info(String message) {}
            @Override public void info(String message, Throwable t) {}
            @Override public void debug(String message) {}
            @Override public void debug(String message, Throwable t) {}
            @Override public void warn(String message) {}
            @Override public void warn(String message, Throwable t) {}
            @Override public void error(String message) { errors.append(message).append('\n'); }
            @Override public void error(String message, Throwable t) { errors.append(message).append('\n'); }
        };
        try (FileInputStream in = new FileInputStream(signature)) {
            SignatureChecker checker = new SignatureChecker(in, ignoredPackages, logger);
            // 默认 sourcePath 为 null，visitSource 回调会 NPE；无源码定位需求，置空列表
            checker.setSourcePath(Collections.emptyList());
            checker.setCheckJars(true);
            checker.process(jarFile);
        }
        return errors.toString();
    }
}
