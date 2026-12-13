/*
 * This file is part of commodore, licensed under the MIT License.
 *
 *  Copyright (c) lucko (Luck) <luck@lucko.me>
 *  Copyright (c) contributors
 *
 *  Permission is hereby granted, free of charge, to any person obtaining a copy
 *  of this software and associated documentation files (the "Software"), to deal
 *  in the Software without restriction, including without limitation the rights
 *  to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 *  copies of the Software, and to permit persons to whom the Software is
 *  furnished to do so, subject to the following conditions:
 *
 *  The above copyright notice and this permission notice shall be included in all
 *  copies or substantial portions of the Software.
 *
 *  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 *  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 *  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 *  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 *  OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 *  SOFTWARE.
 */

/*
 * ============================================================================
 * ZthPatches 补丁说明（2026-12-14）
 *
 * 本文件是 Lamp 3.3.6 中 revxrsal.commands.bukkit.brigadier.BukkitVersion 的
 * 兼容性修补版。源文件故意放在 shadowJar relocation 之后的包名下
 * （ink.magma.zthpatches.libraries.revxrsal...），配合 build.gradle 里
 * shadowJar 的 exclude 把 Lamp 自带的那份剔除，最终 jar 里只有这一份实现。
 * 如果哪天换了 relocationPrefix，这里要跟着改。
 *
 * 原实现假定 Bukkit 版本号前三段全是数字，直接把第三段丢给
 * Integer.parseInt。Minecraft 26.x 起 Paper/Purpur 的 API 版本串变成了
 * 「26.3.build.2662-stable」这种带 build 段的新格式，第三段是 "build"，
 * 于是 static 初始化抛 NumberFormatException，进而 CommodoreProvider 类
 * 初始化失败，整个插件 onEnable 炸掉。
 *
 * 修补内容：
 * 1. 第三段只在确实是数字时才当 patch 号解析（与 Lamp 4.0.1 上游修复一致）；
 * 2. 版本串整体解析失败时回退为 0.0.0，此时 Brigadier 集成判定为不支持，
 *    Lamp 会安静地退回到 Bukkit 命令注册，不再让插件启用失败。
 * ============================================================================
 */

package ink.magma.zthpatches.libraries.revxrsal.commands.bukkit.brigadier;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * A utility for providing information about the server implementation
 * and version
 */
final class BukkitVersion {

    private static final boolean IS_PAPER;

    private static final int MAJOR_VERSION, MINOR_VERSION, PATCH_NUMBER;

    /**
     * The current version string, for example 1_17_R1
     */
    private static final String VERSION = fetchVersion();

    /**
     * The CraftBukkit package
     */
    private static final String CB_PACKAGE = Bukkit.getServer().getClass().getPackage().getName();

    static {
        int major = 0, minor = 0, patch = 0;
        try {
            Pattern dot = Pattern.compile(".", Pattern.LITERAL);
            String bukkitVersion = Bukkit.getServer().getBukkitVersion();
            int dash = bukkitVersion.indexOf('-');
            String versionPart = dash == -1 ? bukkitVersion : bukkitVersion.substring(0, dash);
            String[] version = dot.split(versionPart);
            if (version.length >= 2) {
                major = Integer.parseInt(version[0]);
                minor = Integer.parseInt(version[1]);
                if (version.length >= 3) {
                    String minorSlice = version[2];
                    // 26.x 起可能是 "build" 之类的非数字段（如 26.3.build.2662-stable）
                    if (minorSlice.matches("\\d+"))
                        patch = Integer.parseInt(minorSlice);
                }
            }
        } catch (Throwable ignored) {
            // 版本串无法识别时降级：Brigadier 不支持，插件其他功能不受影响
            major = 0;
            minor = 0;
            patch = 0;
        }
        MAJOR_VERSION = major;
        MINOR_VERSION = minor;
        PATCH_NUMBER = patch;

        IS_PAPER = isClassPresent("com.destroystokyo.paper.PaperConfig");
    }

    private BukkitVersion() {
    }

    /**
     * Returns the version of the server, e.g. v1_16_R2
     *
     * @return The server version
     */
    private static @NotNull String fetchVersion() {
        Server server = Bukkit.getServer();
        try {
            String packageName = server.getClass().getPackage().getName();
            return packageName.substring(packageName.lastIndexOf('.') + 1);
        } catch (Throwable throwable) {
            return "";
        }
    }

    /**
     * Tests whether is the given version supported by this server
     */
    public static boolean supports(int major, int minor) {
        return supports(major, minor, 0);
    }

    /**
     * Tests whether is the given version supported by this server
     */
    public static boolean supports(int major, int minor, int patch) {
        if (MAJOR_VERSION > major) {
            return true;
        } else if (MAJOR_VERSION == major) {
            if (MINOR_VERSION > minor) {
                return true;
            } else if (MINOR_VERSION == minor) {
                return PATCH_NUMBER >= patch;
            }
        }
        return false;
    }

    /**
     * Returns the major version for the current server. For example,
     * in 1.11.2 this would be 11.
     *
     * @return The current version.
     */
    public static int minorVersion() {
        return MINOR_VERSION;
    }

    /**
     * Returns the patch number for the current server. For example,
     * in 1.11.2 this would be 2.
     *
     * @return The current version.
     */
    public static int patchNumber() {
        return PATCH_NUMBER;
    }

    /**
     * Returns the current version string, for example v1_17_R1
     *
     * @return The server version
     */
    public static @NotNull String version() {
        return VERSION;
    }

    /**
     * Returns the NMS class with the given name. The name must not contain
     * the net.minecraft.server prefix.
     */
    public static @NotNull Class<?> findNmsClass(@NotNull String... names) {
        for (String name : names) {
            Class<?> c = classOrNull("net.minecraft.server." + name);
            if (c != null)
                return c;
            c = classOrNull("net.minecraft.server." + VERSION + "." + name);
            if (c != null)
                return c;
            c = classOrNull("net.minecraft." + name);
            if (c != null)
                return c;
        }
        throw new IllegalStateException("Class not found. Names searched: " + Arrays.toString(names) + ".");
    }

    /**
     * Finds and returns the specified class from the CraftBukkit implementation.
     *
     * @param name The name of the class to find
     * @return The found class.
     */
    public static @NotNull Class<?> findOcbClass(@NotNull String name) {
        try {
            return Class.forName(CB_PACKAGE + '.' + name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Class not found: " + name, e);
        }
    }

    /**
     * Tests whether this version is running PaperSpigot
     *
     * @return If this is PaperSpigot
     */
    public static boolean isPaper() {
        return IS_PAPER;
    }

    /**
     * Tests whether is brigadier supported or not
     *
     * @return if brigadier is supported or not
     */
    public static boolean isBrigadierSupported() {
        if (supports(1, 19, 1))
            return isPaper();
        else
            return supports(1, 13);
    }

    private static boolean isClassPresent(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static @Nullable Class<?> classOrNull(@NotNull String name) {
        try {
            return Class.forName(name);
        } catch (Throwable t) {
            return null;
        }
    }
}