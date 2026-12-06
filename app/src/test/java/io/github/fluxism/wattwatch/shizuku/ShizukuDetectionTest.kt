package io.github.fluxism.wattwatch.shizuku

import io.github.fluxism.wattwatch.data.model.GuardrailTier
import io.github.fluxism.wattwatch.data.parser.SystemGuardrails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShizukuDetectionTest {

    @Test
    fun detectsOfficialShizuku() {
        val resolved = ShizukuConnectionManager.resolveShizukuPackage(
            permissionPackage = ShizukuConnectionManager.SHIZUKU_PACKAGE,
            binderHandlerPackages = listOf(ShizukuConnectionManager.SHIZUKU_PACKAGE),
            knownInstalledPackages = listOf(ShizukuConnectionManager.SHIZUKU_PACKAGE),
            hasLauncherIntent = { it == ShizukuConnectionManager.SHIZUKU_PACKAGE },
        )
        assertEquals(ShizukuConnectionManager.SHIZUKU_PACKAGE, resolved)
    }

    @Test
    fun detectsShizukuNextStealthAndPrefersLaunchableCopyOverStub() {
        val stealthPkg = "com.custom.shizuku.next.stealth"
        val resolved = ShizukuConnectionManager.resolveShizukuPackage(
            permissionPackage = null,
            binderHandlerPackages = listOf(ShizukuConnectionManager.SHIZUKU_PACKAGE, stealthPkg),
            knownInstalledPackages = listOf(ShizukuConnectionManager.SHIZUKU_PACKAGE),
            hasLauncherIntent = { it == stealthPkg },
        )
        assertEquals(stealthPkg, resolved)
    }

    @Test
    fun detectsShizukuPlusAndProtectsDynamicShizukuPackage() {
        val resolved = ShizukuConnectionManager.resolveShizukuPackage(
            permissionPackage = null,
            binderHandlerPackages = listOf("af.shizuku.plus.api"),
            knownInstalledPackages = listOf("af.shizuku.plus.api"),
            hasLauncherIntent = { it == "af.shizuku.plus.api" },
        )
        assertEquals("af.shizuku.plus.api", resolved)
        assertEquals(GuardrailTier.PROTECTED, SystemGuardrails.classify("af.shizuku.plus.api", 10500, false))

        val stealthPkg = "org.stealth.shizuku.next"
        SystemGuardrails.registerProtectedPackage(stealthPkg)
        assertEquals(GuardrailTier.PROTECTED, SystemGuardrails.classify(stealthPkg, 10502, false))
    }

    @Test
    fun returnsNullWhenNoShizukuVariantInstalled() {
        val resolved = ShizukuConnectionManager.resolveShizukuPackage(
            permissionPackage = null,
            binderHandlerPackages = emptyList(),
            knownInstalledPackages = emptyList(),
            hasLauncherIntent = { false },
        )
        assertNull(resolved)
    }
}
