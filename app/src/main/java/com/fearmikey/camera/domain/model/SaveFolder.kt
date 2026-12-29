package com.fearmikey.camera.domain.model

/** Shared folders Android lets an app save both photos and videos in without a permission. */
enum class SaveParent(val directory: String) {
    DCIM("DCIM"), PICTURES("Pictures")
}

/**
 * Where new photos and videos go (Settings > General > Save folder): one folder below DCIM or
 * Pictures. Astro sessions and Night test data keep folders of their own.
 *
 * Only [of] and [fromStored] make one, so its name is always one that MediaStore takes unchanged.
 * Stored as [relativePath] (string key save_folder).
 */
@ConsistentCopyVisibility
data class SaveFolder private constructor(val parent: SaveParent, val name: String) {

    /** MediaStore's RELATIVE_PATH, also how the settings show the folder. */
    val relativePath: String get() = "${parent.directory}/$name"

    /** Neither of the two folders offered by name. */
    val isCustom: Boolean get() = this !in presets

    /** Why a folder name can't be used; [message] is shown under the text field. */
    enum class NameProblem(val message: String) {
        EMPTY("Enter a folder name"),
        SLASH("One folder only, without / or \\"),
        DOT("The name can't start or end with a dot"),
        CHARACTER("These can't be used: \" * : < > ? |"),
        TOO_LONG("Use $MAX_NAME_LENGTH characters or fewer"),
    }

    companion object {
        /** Android's file systems take 255 bytes; this many characters fit in any script. */
        const val MAX_NAME_LENGTH = 64

        val CAMERA = SaveFolder(SaveParent.DCIM, "Camera")
        val ASPICIO = SaveFolder(SaveParent.PICTURES, "Aspicio")
        val DEFAULT = CAMERA
        val presets = listOf(CAMERA, ASPICIO)

        /** What is wrong with the typed [name] (spaces around it don't count), or null. */
        fun problem(name: String): NameProblem? {
            val trimmed = name.trim()
            return when {
                trimmed.isEmpty() -> NameProblem.EMPTY
                trimmed.any { it == '/' || it == '\\' } -> NameProblem.SLASH
                // Also "." and ".."; a leading dot hides the folder, a trailing one is dropped on some file systems.
                trimmed.startsWith('.') || trimmed.endsWith('.') -> NameProblem.DOT
                trimmed.any { it in "\"*:<>?|" || it.isISOControl() } -> NameProblem.CHARACTER
                trimmed.length > MAX_NAME_LENGTH -> NameProblem.TOO_LONG
                else -> null
            }
        }

        /**
         * The folder [name] in [parent], or null when the name can't be used. Shared storage ignores
         * case, so "camera" in DCIM is the folder that is already there.
         */
        fun of(parent: SaveParent, name: String): SaveFolder? {
            if (problem(name) != null) return null
            val folder = SaveFolder(parent, name.trim())
            return presets.firstOrNull { it.relativePath.equals(folder.relativePath, ignoreCase = true) } ?: folder
        }

        /** The stored folder; [DEFAULT] when nothing (or nothing usable) is stored. */
        fun fromStored(stored: String?): SaveFolder {
            val parent = SaveParent.entries.firstOrNull { it.directory == stored?.substringBefore('/') } ?: return DEFAULT
            return of(parent, stored.orEmpty().substringAfter('/', "")) ?: DEFAULT
        }
    }
}
