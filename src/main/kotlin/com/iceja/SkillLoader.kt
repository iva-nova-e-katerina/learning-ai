package com.iceja

import java.io.File

/**
 * Represents a loaded skill.
 *
 * A skill is a folder under skills/ containing at minimum a SKILL.md file.
 * The SKILL.md file has YAML frontmatter (name, description) and a Markdown body.
 */
data class Skill(
    val name: String,
    val description: String,
    val body: String,
    val path: File,
    val dir: File,
)

/**
 * Loads and manages skills from the local skills/ directory.
 *
 * Only skill metadata (name + description) is kept eagerly in memory so the
 * system prompt stays small. The full body is loaded on demand via the Skill
 * tool and returned as a tool result so the LLM receives the knowledge without
 * invalidating the prompt cache.
 */
class SkillLoader(private val skillsDir: File) {

    private val skills = mutableMapOf<String, Skill>()

    init {
        loadSkills()
    }

    private fun parseSkillMd(file: File): Skill? {
        val content = file.readText()

        // Match YAML frontmatter between --- markers, then the rest as body.
        val regex = Regex("""^---\s*\n(.*?)\n---\s*\n(.*)$""", RegexOption.DOT_MATCHES_ALL)
        val match = regex.find(content) ?: return null
        val (frontmatter, body) = match.destructured

        val metadata = mutableMapOf<String, String>()
        for (rawLine in frontmatter.trim().lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || !line.contains(":")) continue
            val key = line.substringBefore(":").trim()
            val value = line.substringAfter(":").trim()
                .removeSurrounding("\"", "\"")
                .removeSurrounding("'", "'")
            metadata[key] = value
        }

        val name = metadata["name"] ?: return null
        val description = metadata["description"] ?: return null

        return Skill(
            name = name,
            description = description,
            body = body.trim(),
            path = file,
            dir = file.parentFile,
        )
    }

    private fun loadSkills() {
        if (!skillsDir.exists() || !skillsDir.isDirectory) return

        for (skillDir in skillsDir.listFiles() ?: emptyArray()) {
            if (!skillDir.isDirectory) continue

            val skillMd = File(skillDir, "SKILL.md")
            if (!skillMd.exists() || !skillMd.isFile) continue

            val skill = parseSkillMd(skillMd)
            if (skill != null) {
                skills[skill.name] = skill
            }
        }
    }

    /**
     * Layer 1: short metadata to put in the system prompt.
     */
    fun getDescriptions(): String =
        if (skills.isEmpty()) "(no skills available)"
        else skills.entries.joinToString("\n") { (name, skill) ->
            "- $name: ${skill.description}"
        }

    /**
     * Layer 2: full SKILL.md body + optional resource hints.
     */
    fun getSkillContent(name: String): String? {
        val skill = skills[name] ?: return null
        val sb = StringBuilder()
        sb.appendLine("# Skill: ${skill.name}")
        sb.appendLine()
        sb.appendLine(skill.body)

        val resources = mutableListOf<String>()
        for ((folder, label) in listOf(
            "scripts" to "Scripts",
            "references" to "References",
            "assets" to "Assets"
        )) {
            val folderFile = File(skill.dir, folder)
            val files = folderFile.listFiles()?.filter { it.isFile } ?: emptyList()
            if (files.isNotEmpty()) {
                resources.add("${label}: ${files.joinToString(", ") { it.name }}")
            }
        }

        if (resources.isNotEmpty()) {
            sb.appendLine()
            val relDir = skill.dir.relativeToOrSelf(WORKDIR).path
            sb.appendLine("**Available resources in ${relDir.ifEmpty { "." }}:**")
            resources.forEach { sb.appendLine("- $it") }
            sb.appendLine()
            sb.appendLine("Read resource files using relative paths, e.g. `${relDir}/assets/signatures.txt`.")
        }

        return sb.toString()
    }

    fun listSkills(): List<String> = skills.keys.toList()
}
