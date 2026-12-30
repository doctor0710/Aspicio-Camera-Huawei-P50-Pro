package com.fearmikey.camera.domain.model

import com.fearmikey.camera.domain.model.SaveFolder.NameProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveFolderTest {

    @Test
    fun existingUsersKeepDcimCamera() {
        assertEquals("DCIM/Camera", UserPreferences().saveFolders.main.relativePath)
        assertSame(SaveFolder.CAMERA, SaveFolder.fromStored(null))
    }

    @Test
    fun everyFolderSurvivesBeingStored() {
        val custom = SaveParent.entries.map { SaveFolder.of(it, "Trip 2026 (été) 日本")!! }
        assertEquals(listOf("DCIM/Trip 2026 (été) 日本", "Pictures/Trip 2026 (été) 日本"), custom.map { it.relativePath })
        (SaveFolder.presets + custom).forEach { assertEquals(it, SaveFolder.fromStored(it.relativePath)) }
    }

    @Test
    fun unusableStoredValuesFallBackToDcimCamera() {
        listOf(
            "", "/", "DCIM", "DCIM/", "DCIM/ ", "DCIM/..", "DCIM/a/b", "DCIM/a:b", "Pictures/.hidden",
            "Download/Aspicio", "dcim/Trip", "/DCIM/Trip", "Trip", "Pictures/" + "x".repeat(65),
        ).forEach { assertSame("'$it'", SaveFolder.CAMERA, SaveFolder.fromStored(it)) }
    }

    @Test
    fun spacesAroundTheNameAreDropped() {
        assertEquals("Pictures/My trip", SaveFolder.of(SaveParent.PICTURES, "  My trip \u00A0")!!.relativePath)
    }

    @Test
    fun namesAndroidCannotStoreAreRefused() {
        val expected = mapOf(
            "" to NameProblem.EMPTY,
            "   " to NameProblem.EMPTY,
            "a/b" to NameProblem.SLASH,
            "../Camera" to NameProblem.SLASH,
            "a\\b" to NameProblem.SLASH,
            "." to NameProblem.DOT,
            ".." to NameProblem.DOT,
            ".hidden" to NameProblem.DOT,
            "trip." to NameProblem.DOT,
            "a\nb" to NameProblem.CHARACTER,
            "a\u0000b" to NameProblem.CHARACTER,
            "a\u007Fb" to NameProblem.CHARACTER,
        ) + "\"*:<>?|".associate { "a${it}b" to NameProblem.CHARACTER }
        expected.forEach { (name, problem) ->
            assertEquals("'$name'", problem, SaveFolder.problem(name))
            assertNull("'$name'", SaveFolder.of(SaveParent.DCIM, name))
        }
        listOf("Trip", "v1.2", "It's me & you", "a-b_c (1)", "#1").forEach { assertNull("'$it'", SaveFolder.problem(it)) }
    }

    @Test
    fun longNamesAreRefusedAndTheLongestFitsTheFileSystem() {
        val longest = "日".repeat(SaveFolder.MAX_NAME_LENGTH)
        assertNull(SaveFolder.problem(longest))
        assertTrue(longest.toByteArray().size <= 255)
        assertEquals(NameProblem.TOO_LONG, SaveFolder.problem(longest + "日"))
    }

    @Test
    fun aPresetTypedAsCustomIsThePreset() {
        assertSame(SaveFolder.CAMERA, SaveFolder.of(SaveParent.DCIM, "camera"))
        assertSame(SaveFolder.ASPICIO, SaveFolder.of(SaveParent.PICTURES, "ASPICIO"))
        assertFalse(SaveFolder.CAMERA.isCustom)
        assertTrue(SaveFolder.of(SaveParent.PICTURES, "Camera")!!.isCustom)
    }
}
