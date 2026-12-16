package net.kdt.pojavlaunch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Regression tests for the ABI marker packaged in each public APK flavor. */
public class ArchitectureAbiTest {
    private String previousPackageArchitecture;

    @Before
    public void rememberPackageArchitecture() {
        previousPackageArchitecture = Architecture.PACKAGE_ARCHITECTURE;
    }

    @After
    public void restorePackageArchitecture() {
        Architecture.PACKAGE_ARCHITECTURE = previousPackageArchitecture;
    }

    @Test
    public void arm32PackageOnlyAllowsArm32Runtime() {
        Architecture.PACKAGE_ARCHITECTURE = "armeabi-v7a";

        assertTrue(Architecture.supports(Architecture.ARCH_ARM));
        assertFalse(Architecture.supports(Architecture.ARCH_ARM64));
        assertFalse(Architecture.supports(Architecture.ARCH_X86));
    }

    @Test
    public void arm64PackageOnlyAllowsArm64Runtime() {
        Architecture.PACKAGE_ARCHITECTURE = "arm64-v8a";

        assertTrue(Architecture.supports(Architecture.ARCH_ARM64));
        assertFalse(Architecture.supports(Architecture.ARCH_ARM));
        assertFalse(Architecture.supports(Architecture.ARCH_X86_64));
    }

    @Test
    public void universalAndUnmarkedLocalBuildsPreserveAllAbiSupport() {
        for (String marker : new String[]{"universal", "unknown"}) {
            Architecture.PACKAGE_ARCHITECTURE = marker;

            assertTrue(Architecture.supports(Architecture.ARCH_ARM));
            assertTrue(Architecture.supports(Architecture.ARCH_ARM64));
            assertTrue(Architecture.supports(Architecture.ARCH_X86));
            assertTrue(Architecture.supports(Architecture.ARCH_X86_64));
            assertFalse(Architecture.supports(Architecture.UNSUPPORTED_ARCH));
        }
    }

    @Test
    public void abiNamesRemainDistinctFromRuntimeArchitectureNames() {
        assertTrue("armeabi-v7a".equals(Architecture.archAsAbi(Architecture.ARCH_ARM)));
        assertTrue("arm".equals(Architecture.archAsString(Architecture.ARCH_ARM)));
        assertTrue("arm64-v8a".equals(Architecture.archAsAbi(Architecture.ARCH_ARM64)));
        assertTrue("arm64".equals(Architecture.archAsString(Architecture.ARCH_ARM64)));
    }
}
