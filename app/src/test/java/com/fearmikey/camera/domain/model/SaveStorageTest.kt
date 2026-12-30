package com.fearmikey.camera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SaveStorageTest {

    private val card = SdCard("8946-1900", writable = true, freeBytes = 10_000_000_000, fileSystem = "exfat")

    private fun choose(storage: SaveStorage, card: SdCard?) = SaveTarget.choose(storage, card)

    @Test
    fun thePhoneIsTheDefaultAndStaysItWithACardInserted() {
        assertEquals(SaveStorage.PHONE, UserPreferences().saveFolders.storage)
        listOf(null, "", "USB").forEach { assertEquals(SaveStorage.PHONE, SaveStorage.fromStored(it)) }
        SaveStorage.entries.forEach { assertEquals(it, SaveStorage.fromStored(it.name)) }
        assertEquals(SaveTarget(null), choose(SaveStorage.PHONE, card))
        assertEquals("no notice without a card either", SaveTarget(null), choose(SaveStorage.PHONE, null))
    }

    @Test
    fun theChosenCardIsUsedOnlyWhileItCanBeWritten() {
        assertEquals(SaveTarget(card), choose(SaveStorage.SD_CARD, card))
        assertEquals(SaveTarget(null, CardProblem.MISSING), choose(SaveStorage.SD_CARD, null))
        assertEquals(SaveTarget(null, CardProblem.READ_ONLY), choose(SaveStorage.SD_CARD, card.copy(writable = false)))
    }

    @Test
    fun anAlmostFullCardCountsAsFull() {
        val full = card.copy(freeBytes = SdCard.MIN_FREE_BYTES - 1)
        assertEquals(SaveTarget(null, CardProblem.FULL), choose(SaveStorage.SD_CARD, full))
        val enough = card.copy(freeBytes = SdCard.MIN_FREE_BYTES)
        assertEquals(SaveTarget(enough), choose(SaveStorage.SD_CARD, enough))
    }

    /** Runs a write where the listed places fail; returns the result, the places tried and the problems reported. */
    private fun write(first: SaveTarget, vararg failing: String): Triple<String?, List<String>, List<CardProblem>> {
        val tried = mutableListOf<String>()
        val problems = mutableListOf<CardProblem>()
        val result = SaveTarget.write(first, { problems += it }) { card ->
            val place = if (card != null) "card" else "phone"
            tried += place
            place.takeIf { it !in failing }
        }
        return Triple(result, tried, problems)
    }

    @Test
    fun aCardThatFailsNeverCostsThePhoto() {
        assertEquals(Triple("card", listOf("card"), emptyList<CardProblem>()), write(SaveTarget(card)))
        assertEquals(Triple("phone", listOf("card", "phone"), listOf(CardProblem.FAILED)), write(SaveTarget(card), "card"))
        assertEquals(
            Triple("phone", listOf("phone"), listOf(CardProblem.MISSING)),
            write(SaveTarget(null, CardProblem.MISSING)),
        )
        assertEquals(Triple("phone", listOf("phone"), emptyList<CardProblem>()), write(SaveTarget(null)))
    }

    @Test
    fun nothingIsReportedAsSavedToThePhoneWhenThePhoneFailsToo() {
        val (result, tried, problems) = write(SaveTarget(card), "card", "phone")
        assertNull(result)
        assertEquals(listOf("card", "phone"), tried)
        assertEquals(emptyList<CardProblem>(), problems)
    }

    @Test
    fun videosStopBeforeFat32OrAFullCardWouldCutThemOff() {
        assertEquals("exFAT: only the free space", card.freeBytes - SdCard.RESERVED_BYTES, card.videoSizeLimit)
        listOf("vfat", "exfat").forEach {
            val small = card.copy(fileSystem = it, freeBytes = SdCard.MIN_FREE_BYTES)
            assertEquals(it, SdCard.MIN_FREE_BYTES - SdCard.RESERVED_BYTES, small.videoSizeLimit)
        }
        listOf("vfat", "msdos", null).forEach {
            assertEquals("$it", SdCard.FAT32_VIDEO_LIMIT, card.copy(fileSystem = it).videoSizeLimit)
        }
        assert(SdCard.FAT32_VIDEO_LIMIT < 4L * 1024 * 1024 * 1024 - 1)
    }

    @Test
    fun theMountTableGivesTheCardsOwnFileSystem() {
        val table = """
            1 0 253:5 / / ro,relatime master:1 - ext4 /dev/block/dm-5 ro
            80 70 0:61 / /storage/8946-1900 rw,nosuid shared:36 - fuse /dev/fuse rw,user_id=0
            81 70 7:305 / /mnt/media_rw/8946-1900 rw,nosuid shared:35 - vfat /dev/block/vold/public:7,305 rw
            82 70 7:306 / /mnt/media_rw/AAAA-BBBB rw - exfat /dev/block/vold/public:7,306 rw
            broken line
        """.trimIndent()
        assertEquals("vfat", MountTable.fileSystemOf("8946-1900", table.lineSequence()))
        assertEquals("exfat", MountTable.fileSystemOf("aaaa-bbbb", table.lineSequence()))
        assertNull(MountTable.fileSystemOf("1234-5678", table.lineSequence()))
    }
}
