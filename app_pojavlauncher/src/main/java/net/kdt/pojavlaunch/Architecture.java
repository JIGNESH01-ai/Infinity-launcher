package net.kdt.pojavlaunch;

import android.os.Build;

/**
 * This class aims at providing a simple and easy way to deal with the device architecture.
 */
public class Architecture {
	public static final int UNSUPPORTED_ARCH = -1;
	public static final int ARCH_ARM64 = 0x1;
	public static final int ARCH_ARM = 0x2;
	public static final int ARCH_X86 = 0x4;
	public static final int ARCH_X86_64 = 0x8;

	/**
	 * Architecture that the packaged native libraries were built for, as
	 * recorded at build time in {@code assets/native_abi.txt} by the per-ABI
	 * product flavors. One of "arm64-v8a", "armeabi-v7a", "universal", or
	 * "unknown" if the archive does not declare it (e.g. a local ad-hoc build).
	 *
	 * This describes what is *inside* the APK. It is intentionally independent
	 * from the device, because a 32-bit-only install cannot load a 64-bit
	 * library even when the CPU supports it, and vice versa.
	 */
	public static String PACKAGE_ARCHITECTURE = "unknown";

	/**
	 * Whether this installation contains the native libraries required to run
	 * {@code architecture}. A per-ABI install only ships one set of native
	 * libraries, so a 64-bit device running the 32-bit build must not be told
	 * that 64-bit runtimes are usable.
	 */
	public static boolean supports(int architecture) {
		if (architecture == UNSUPPORTED_ARCH) return false;
		if ("universal".equals(PACKAGE_ARCHITECTURE) || "unknown".equals(PACKAGE_ARCHITECTURE)) return true;
		return PACKAGE_ARCHITECTURE.equals(archAsAbi(architecture));
	}

	/**
	 * Convert an architecture value into the Android ABI directory name used
	 * inside APKs. This intentionally differs from {@link #archAsString(int)},
	 * whose shorter "arm"/"arm64" values are used by the Java runtime server.
	 */
	public static String archAsAbi(int arch) {
		switch (arch) {
			case ARCH_ARM64: return "arm64-v8a";
			case ARCH_ARM: return "armeabi-v7a";
			case ARCH_X86_64: return "x86_64";
			case ARCH_X86: return "x86";
			default: return "UNSUPPORTED_ABI";
		}
	}

	/**
	 * Installs the packaged ABI marker, if present, into PACKAGE_ARCHITECTURE.
	 * Must be called with an AssetManager before any compatibility check.
	 */
	public static void loadPackagedArchitecture(android.content.res.AssetManager assets) {
		try {
			String declared = net.kdt.pojavlaunch.Tools.read(assets.open("native_abi.txt")).trim();
			if (declared.length() > 0) PACKAGE_ARCHITECTURE = declared;
		} catch (Throwable ignored) {
			PACKAGE_ARCHITECTURE = "unknown";
		}
	}

	/* On both 32-bit ARM and x86, the top 1GB is reserved for kernel use. */
	public static final long ADDRESS_SPACE_LIMIT_32_BIT = 0xbfffffffL;
	/*
	 * Technically, this is supposed to be 48 bits on x86_64, but nobody's allocating
	 * 524288 terabytes of RAM on Pojav any time soon.
	 */
	public static final long ADDRESS_SPACE_LIMIT_64_BIT = 0x7fffffffffL;

	/**
	 * Get the highest byte accessible within the process's address space.
	 * @return the highest byte accessible within the process's address space.
	 */
	public static long getAddressSpaceLimit() {
		return is64BitsDevice() ? ADDRESS_SPACE_LIMIT_64_BIT : ADDRESS_SPACE_LIMIT_32_BIT;
	}

	/**
	 * Whether the current app process runs as 64-bit on 64-bit-capable hardware.
	 * @return true when this process can load 64-bit native libraries.
	 */
	public static boolean is64BitsDevice(){
		// Process.is64Bit() reflects the ABI the current process was started
		// with. That is what matters here: the 32-bit distribution keeps running
		// as a 32-bit process even on a 64-bit device, so it cannot load a
		// 64-bit Java runtime or a 64-bit native library.
		return android.os.Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.length != 0;
	}

	/**
	 * Whether the current app process runs as 32-bit. A 32-bit APK on 64-bit
	 * hardware returns true because it cannot load 64-bit libraries.
	 * @return true when this process is 32-bit
	 */
	public static boolean is32BitsDevice(){
		return !is64BitsDevice();
	}

	/**
	 * Tells the device supported architecture.
	 * Since mips(/64) has been phased out long ago, is isn't checked here.
	 *
	 * @return ARCH_ARM || ARCH_ARM64 || ARCH_X86 || ARCH_86_64
	 */
	public static int getDeviceArchitecture(){
		if(isx86Device()){
			return is64BitsDevice() ? ARCH_X86_64 : ARCH_X86;
		}
		return is64BitsDevice() ? ARCH_ARM64 : ARCH_ARM;
	}

	/**
	 * Tell is the device is based on an x86 processor.
	 * It doesn't tell if the device is 64 or 32 bits.
	 * @return Whether or not the device is x86 based.
	 */
	public static boolean isx86Device(){
		//We check the whole range of supported ABIs,
		//Since asus zenfones can place arm before their native instruction set.
		String[] ABI = is64BitsDevice() ? Build.SUPPORTED_64_BIT_ABIS : Build.SUPPORTED_32_BIT_ABIS;
		if (ABI.length == 0) ABI = Build.SUPPORTED_ABIS;
		int comparedArch = is64BitsDevice() ? ARCH_X86_64 : ARCH_X86;
		for (String str : ABI) {
			if (archAsInt(str) == comparedArch) return true;
		}
		return false;
	}



	/**
	 * Convert an architecture from a String to an int.
	 * @param arch The architecture as a String
	 * @return The architecture as an int, can be UNSUPPORTED_ARCH if unknown.
	 */
	public static int archAsInt(String arch){
		arch = arch.toLowerCase().trim().replace(" ", "");
		if(arch.contains("arm64") || arch.equals("aarch64")) return ARCH_ARM64;
		if(arch.contains("arm") || arch.equals("aarch32")) return ARCH_ARM;
		if(arch.contains("x86_64") || arch.contains("amd64")) return ARCH_X86_64;
		if(arch.contains("x86") || (arch.startsWith("i") && arch.endsWith("86"))) return ARCH_X86;
		//Shouldn't happen
		return UNSUPPORTED_ARCH;
	}

	/**
	 * Convert to a string an architecture.
	 * @param arch The architecture as an int.
	 * @return "arm64" || "arm" || "x86_64" || "x86" || "UNSUPPORTED_ARCH"
	 */
	public static String archAsString(int arch){
		if(arch == ARCH_ARM64) return "arm64";
		if(arch == ARCH_ARM) return "arm";
		if(arch == ARCH_X86_64) return "x86_64";
		if(arch == ARCH_X86) return "x86";
		return "UNSUPPORTED_ARCH";
	}

}
