package com.madebykozo.driftlauncher.data

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UninstallAndPruningTest {

    @Test
    fun isUninstallableFlags_regularUserApp_returnsTrue() {
        assertTrue(
            AppRepository.isUninstallableFlags(
                isSelf = false,
                applicationFlags = 0
            )
        )
        assertTrue(
            AppRepository.isUninstallableFlags(
                isSelf = false,
                applicationFlags = ApplicationInfo.FLAG_HAS_CODE or ApplicationInfo.FLAG_ALLOW_BACKUP
            )
        )
    }

    @Test
    fun isUninstallableFlags_updatedSystemApp_returnsTrue() {
        val flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        assertTrue(
            AppRepository.isUninstallableFlags(
                isSelf = false,
                applicationFlags = flags
            )
        )
    }

    @Test
    fun isUninstallableFlags_stockSystemApp_returnsFalse() {
        assertFalse(
            AppRepository.isUninstallableFlags(
                isSelf = false,
                applicationFlags = ApplicationInfo.FLAG_SYSTEM
            )
        )
        assertFalse(
            AppRepository.isUninstallableFlags(
                isSelf = false,
                applicationFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_PERSISTENT
            )
        )
    }

    @Test
    fun isUninstallableFlags_selfPackage_returnsFalseEvenForUserApp() {
        assertFalse(
            AppRepository.isUninstallableFlags(
                isSelf = true,
                applicationFlags = 0
            )
        )
        assertFalse(
            AppRepository.isUninstallableFlags(
                isSelf = true,
                applicationFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            )
        )
    }

    @Test
    fun prunePackageList_removesUninstalledPackageAndPreservesOrderForHomeAndEssential() {
        val homePackages = listOf(
            "com.example.alpha",
            "com.example.beta",
            "com.example.gamma",
            "com.example.delta"
        )
        val essentialPackages = listOf(
            "com.example.phone",
            "com.example.beta",
            "com.example.camera"
        )

        val prunedHome = LauncherPreferences.prunePackageList(homePackages, "com.example.beta")
        val prunedEssential = LauncherPreferences.prunePackageList(
            essentialPackages,
            "com.example.beta"
        )

        assertEquals(
            listOf("com.example.alpha", "com.example.gamma", "com.example.delta"),
            prunedHome
        )
        assertEquals(
            listOf("com.example.phone", "com.example.camera"),
            prunedEssential
        )
    }

    @Test
    fun prunePackageList_ignoresBlankOrAbsentPackage() {
        val homePackages = listOf("com.example.alpha", "com.example.beta")

        assertEquals(
            homePackages,
            LauncherPreferences.prunePackageList(homePackages, "   ")
        )
        assertEquals(
            homePackages,
            LauncherPreferences.prunePackageList(homePackages, "com.example.missing")
        )
    }

    @Test
    fun prunePackageSet_removesUninstalledPackageFromRestrictedSet() {
        val restricted = linkedSetOf(
            "com.example.social",
            "com.example.video",
            "com.example.news"
        )

        val pruned = LauncherPreferences.prunePackageSet(restricted, "com.example.video")

        assertEquals(
            linkedSetOf("com.example.social", "com.example.news"),
            pruned
        )
        assertEquals(
            listOf("com.example.social", "com.example.news"),
            pruned.toList()
        )
    }

    @Test
    fun pruneMissingHelpers_removeOnlyUninstalledPackagesAndPreserveOrder() {
        val installed = setOf(
            "com.example.alpha",
            "com.example.gamma",
            "com.example.phone",
            "com.example.social"
        )

        val home = listOf(
            "com.example.alpha",
            "com.example.removed1",
            "com.example.gamma",
            "com.example.removed2"
        )
        val essential = listOf(
            "com.example.removed1",
            "com.example.phone"
        )
        val restricted = linkedSetOf(
            "com.example.removed2",
            "com.example.social",
            "com.example.removed3"
        )

        assertEquals(
            listOf("com.example.alpha", "com.example.gamma"),
            LauncherPreferences.pruneMissingFromList(home, installed)
        )
        assertEquals(
            listOf("com.example.phone"),
            LauncherPreferences.pruneMissingFromList(essential, installed)
        )
        assertEquals(
            setOf("com.example.social"),
            LauncherPreferences.pruneMissingFromSet(restricted, installed)
        )
    }

    @Test
    fun pruneMissingHelpers_emptyInstalledSet_keepsExistingCollectionsIntact() {
        val home = listOf("com.example.alpha", "com.example.beta")
        val restricted = setOf("com.example.social")

        assertEquals(home, LauncherPreferences.pruneMissingFromList(home, emptySet()))
        assertEquals(restricted, LauncherPreferences.pruneMissingFromSet(restricted, emptySet()))
    }
}
