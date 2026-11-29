import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlatformTest {
    /// BoofCV's names, the same as org.boofcpp.MachineInfo's
    @Test
    fun names() {
        assertEquals("linux-x86_64", platformName("Linux", "amd64"))
        assertEquals("linux-arm64", platformName("Linux", "aarch64"))
        assertEquals("linux-arm", platformName("Linux", "arm"))
        assertEquals("linux-x86", platformName("Linux", "i386"))
        assertEquals("macosx-arm64", platformName("Mac OS X", "aarch64"))
        assertEquals("macosx-x86_64", platformName("Mac OS X", "x86_64"))
        assertEquals("windows-x86_64", platformName("Windows 11", "amd64"))
        assertEquals("freebsd-riscv64", platformName("FreeBSD", "riscv64"))
    }
}
