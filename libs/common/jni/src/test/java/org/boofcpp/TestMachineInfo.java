package org.boofcpp;

import org.boofcpp.testing.BoofCPPStandardJUnit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TestMachineInfo extends BoofCPPStandardJUnit {
    /// BoofCV's names for the platforms Java reports
    @Test void platform() {
        assertEquals("linux-x86_64", MachineInfo.platform("Linux", "amd64", false));
        assertEquals("linux-arm64", MachineInfo.platform("Linux", "aarch64", false));
        assertEquals("linux-arm", MachineInfo.platform("Linux", "arm", false));
        assertEquals("linux-x86", MachineInfo.platform("Linux", "i386", false));
        assertEquals("macosx-arm64", MachineInfo.platform("Mac OS X", "aarch64", false));
        assertEquals("macosx-x86_64", MachineInfo.platform("Mac OS X", "x86_64", false));
        assertEquals("windows-x86_64", MachineInfo.platform("Windows 11", "amd64", false));
        assertEquals("android-arm64", MachineInfo.platform("Linux", "aarch64", true));
        assertEquals("freebsd-riscv64", MachineInfo.platform("FreeBSD", "riscv64", false));
    }
}
