package com.fearmikey.camera.data.repository

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import com.fearmikey.camera.domain.model.MountTable
import com.fearmikey.camera.domain.model.SdCard
import java.io.File

/**
 * Finds the SD card that photos and videos can be saved to through MediaStore, which needs no
 * permission. A card set up as internal storage is part of the phone's storage and not listed.
 */
object SdCards {

    /** The mounted card, or null. Read again for every save: the card can be pulled at any time. */
    fun current(context: Context): SdCard? = runCatching {
        val volume = volume(context) ?: return null
        val directory = volume.directory
        SdCard(
            volume = volume.mediaStoreVolumeName ?: return null,
            writable = volume.state == Environment.MEDIA_MOUNTED,
            freeBytes = directory?.let { runCatching { StatFs(it.path).availableBytes }.getOrNull() } ?: 0,
            fileSystem = directory?.let { fileSystem(it.name) },
        )
    }.getOrNull()

    /** Root folder of the card called [volumeName] by MediaStore. */
    fun directory(context: Context, volumeName: String): File? =
        volume(context)?.takeIf { it.mediaStoreVolumeName == volumeName }?.directory

    private fun volume(context: Context): StorageVolume? {
        val known = MediaStore.getExternalVolumeNames(context)
        return context.getSystemService(StorageManager::class.java).storageVolumes.firstOrNull {
            it.isRemovable && !it.isPrimary && it.mediaStoreVolumeName in known &&
                (it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY)
        }
    }

    private fun fileSystem(volumeId: String): String? = runCatching {
        File("/proc/self/mountinfo").useLines { MountTable.fileSystemOf(volumeId, it) }
    }.getOrNull()
}
