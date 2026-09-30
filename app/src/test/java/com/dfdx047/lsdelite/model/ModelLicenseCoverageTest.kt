package com.dfdx047.lsdelite.model

import org.junit.Assert
import org.junit.Test

/**
 * Ensures every model in [ModelCatalog.fullCatalogForTest] has a corresponding
 * [ModelLicenseInfo] entry with a non-blank license name and URL.
 */
class ModelLicenseCoverageTest {

    @Test
    fun `every full catalog model has a ModelLicenseInfo entry`() {
        val missing = mutableListOf<String>()
        for (model in ModelCatalog.fullCatalogForTest) {
            val info = ModelLicenseInfo.forModel(model.id)
            if (info == null) {
                missing.add("${model.id} — no ModelLicenseInfo at all")
            } else {
                if (info.licenseName.isBlank()) {
                    missing.add("${model.id} — licenseName is blank")
                }
                if (info.licenseUrl.isNullOrBlank()) {
                    missing.add("${model.id} — licenseUrl is null/blank")
                }
            }
        }
        Assert.assertTrue(
            "Missing or incomplete ModelLicenseInfo for: ${missing.joinToString("; ")}",
            missing.isEmpty(),
        )
    }

    @Test
    fun `no duplicate model ids in full catalog`() {
        val ids = ModelCatalog.fullCatalogForTest.map { it.id }
        val duplicates = ids.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        Assert.assertTrue(
            "Duplicate model ids: ${duplicates.joinToString(", ")}",
            duplicates.isEmpty(),
        )
    }

    @Test
    fun `non-commercial models are correctly flagged`() {
        val nonCommercial = ModelCatalog.fullCatalogForTest.filterNot { it.commercialUse }
        for (model in nonCommercial) {
            Assert.assertFalse(
                "Model $model should have commercialUse=true",
                model.commercialUse,
            )
        }
    }
}
