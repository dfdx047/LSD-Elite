package com.dfdx047.lsdelite.ui.screens

import org.junit.Assert
import org.junit.Test
import java.io.File

/**
 * Ensures every entry in [SOFTWARE_COMPONENTS] has a non-null projectUrl or assetFileName,
 * and that every referenced assetFileName actually exists under app/src/main/assets/licenses/.
 */
class SoftwareComponentsLicenseTest {

    // Resolve path relative to project root (where gradle runs tests from)
    private val userDir = System.getProperty("user.dir") ?: "."
    private val projectRoot = File(userDir).takeIf { it.name == "LSDElite" }
        ?: File(userDir, "..").canonicalFile
    private val licensesDir = File(projectRoot, "app/src/main/assets/licenses/")

    @Test
    fun `every SOFTWARE_COMPONENTS entry has projectUrl or assetFileName`() {
        val violations = mutableListOf<String>()
        for (comp in SOFTWARE_COMPONENTS) {
            if (comp.projectUrl == null && comp.assetFileName == null) {
                violations.add("${comp.name}: neither projectUrl nor assetFileName")
            }
        }
        Assert.assertTrue(
            "Components without any URL or license asset:\n" + violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    @Test
    fun `all assetFileName values exist in licenses dir`() {
        val missing = mutableListOf<String>()
        for (comp in SOFTWARE_COMPONENTS) {
            comp.assetFileName?.let { fileName ->
                val file = File(licensesDir, fileName)
                if (!file.exists()) {
                    missing.add("${comp.name}: asset '$fileName' not found at ${file.absolutePath}")
                }
            }
        }
        Assert.assertTrue(
            "Missing license assets:\n" + missing.joinToString("\n"),
            missing.isEmpty(),
        )
    }

    @Test
    fun `no empty names in SOFTWARE_COMPONENTS`() {
        val violations = mutableListOf<String>()
        for (comp in SOFTWARE_COMPONENTS) {
            if (comp.name.isBlank()) {
                violations.add("Component with blank name")
            }
            if (comp.license.isBlank()) {
                violations.add("${comp.name}: license is blank")
            }
        }
        Assert.assertTrue(
            "Empty name/license violations:\n" + violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }
}
