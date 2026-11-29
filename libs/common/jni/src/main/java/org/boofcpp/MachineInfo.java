package org.boofcpp;

import java.util.Locale;

/// The platform, which saved benchmark results are tied to. It's computed only from Java's standard properties, so the
/// name doesn't change when an OS moves or reformats where it describes the hardware
public class MachineInfo {
    /// Name of the platform, e.g. linux-x86_64, linux-arm64, macosx-arm64 or android-arm64, BoofCV's names. Same as
    /// the native jar's classifier, which buildSrc's platformName() computes the same way
    public static String platform() {
        return platform(System.getProperty("os.name"), System.getProperty("os.arch"), isAndroid());
    }

    static String platform( String osName, String osArch, boolean android ) {
        String os = osName.toLowerCase(Locale.US);
        String name;
        if (android)
            name = "android";
        else if (os.contains("linux"))
            name = "linux";
        else if (os.contains("mac") || os.contains("darwin"))
            name = "macosx";
        else if (os.contains("windows"))
            name = "windows";
        else
            name = os.replaceAll("[^a-z0-9]+", "");
        return name + "-" + arch(osArch);
    }

    /// The CPU architecture in BoofCV's names: x86_64, arm64, x86 or arm. Others as Java names them
    static String arch( String osArch ) {
        String arch = osArch.toLowerCase(Locale.US);
        switch (arch) {
            case "amd64": case "x86_64": case "x64": return "x86_64";
            case "aarch64": case "arm64": return "arm64";
            case "x86": case "i386": case "i486": case "i586": case "i686": return "x86";
            default: return arch.startsWith("arm") ? "arm" : arch;
        }
    }

    /// True on Android, whose Java reports its OS as Linux
    static boolean isAndroid() {
        return System.getProperty("java.vm.name", "").equals("Dalvik") ||
                System.getProperty("java.vendor", "").contains("Android");
    }
}
