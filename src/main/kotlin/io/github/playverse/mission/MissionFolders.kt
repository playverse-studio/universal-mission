package io.github.playverse.mission

import net.minecraft.resources.ResourceLocation

/** Paths such as `1부/포획`, and which folders and missions are on. The root folder is an empty path. */
internal object MissionFolders {

    private const val MAX_LENGTH = 128

    /** @throws IllegalArgumentException if [path] cannot be told apart from a mission ID or is too long */
    fun normalize(path: String): String {
        require(':' !in path) { "A folder must not contain ':': $path" }
        val normal = path.split('/').map(String::trim).filter(String::isNotEmpty).joinToString("/")
        require(normal.length <= MAX_LENGTH) { "The folder is longer than $MAX_LENGTH characters: $path" }
        return normal
    }

    fun defaultFor(id: ResourceLocation): String = id.path.substringBeforeLast('/', "")

    fun contains(folder: String, path: String): Boolean = folder.isEmpty() || path == folder || path.startsWith("$folder/")

    /** The folder itself, then its parents up to the root. */
    fun withParents(folder: String): Sequence<String> = generateSequence(folder) { if (it.isEmpty()) null else it.substringBeforeLast('/', "") }

    /** The mission's own switch counts first, then the closest folder with one. */
    fun isEnabled(switches: Map<String, Boolean>, id: ResourceLocation, folder: String): Boolean =
        switches[key(id)] ?: withParents(folder).firstNotNullOfOrNull { switches[key(it)] } ?: true

    fun setMission(switches: MutableMap<String, Boolean>, id: ResourceLocation, isEnabled: Boolean) {
        switches[key(id)] = isEnabled
    }

    /** Replaces the switches of everything inside, so that all of it follows the folder. */
    fun setFolder(switches: MutableMap<String, Boolean>, folder: String, isEnabled: Boolean, missions: Collection<ResourceLocation>) {
        missions.forEach { switches.remove(key(it)) }
        switches.keys.removeIf { it.startsWith(FOLDER) && contains(folder, it.removePrefix(FOLDER)) }
        switches[key(folder)] = isEnabled
    }

    private const val FOLDER = "folder:"

    private fun key(folder: String) = FOLDER + folder

    private fun key(id: ResourceLocation) = "mission:$id"
}
