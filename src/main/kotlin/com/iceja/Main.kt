package com.iceja

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Scanner

// =============================================================================
// Configuration
// =============================================================================

val WORKDIR: File = File(System.getProperty("user.dir"))

val API_KEY: String = run {
    val keyFile = File(WORKDIR, "../secret.key")
    if (keyFile.exists()) keyFile.readText().trim()
    else throw IllegalStateException("secret.key not found at ${keyFile.absolutePath}")
}
val BASE_URL: String? = "https://ollama.com"
val MODEL: String = "deepseek-v4-flash"

val httpClient: HttpClient = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(60))
    .build()

// =============================================================================
// Agent Type Registry
// =============================================================================

data class AgentConfig(
    val description: String,
    val tools: List<String>?,  // null means "*" (all)
    val prompt: String,
)

val AGENT_TYPES: Map<String, AgentConfig> = mapOf(
    "explore" to AgentConfig(
        description = "Read-only agent for exploring code, finding files, searching",
        tools = listOf("bash", "read_file"),
        prompt = "You are an exploration agent. Search and analyze, but never modify files. Return a concise summary.",
    ),
    "code" to AgentConfig(
        description = "Full agent for implementing features and fixing bugs",
        tools = null,  // all tools
        prompt = "You are a coding agent. Implement the requested changes efficiently.",
    ),
    "plan" to AgentConfig(
        description = "Planning agent for designing implementation strategies",
        tools = listOf("bash", "read_file"),
        prompt = "You are a planning agent. Analyze the codebase and output a numbered implementation plan. Do NOT make changes.",
    ),
)

fun getAgentDescriptions(): String =
    AGENT_TYPES.entries.joinToString("\n") { (name, cfg) ->
        "- $name: ${cfg.description}"
    }

// =============================================================================
// TodoManager
// =============================================================================

data class TodoItem(val content: String, val status: String, val activeForm: String)

class TodoManager {
    private val items = mutableListOf<TodoItem>()

    fun update(newItems: List<JSONObject>): String {
        val validated = mutableListOf<TodoItem>()
        var inProgress = 0

        for ((i, item) in newItems.withIndex()) {
            val content = item.optString("content", "").trim()
            val status = item.optString("status", "pending").lowercase()
            val active = item.optString("activeForm", "").trim()

            if (content.isEmpty() || active.isEmpty())
                throw IllegalArgumentException("Item $i: content and activeForm required")
            if (status !in listOf("pending", "in_progress", "completed"))
                throw IllegalArgumentException("Item $i: invalid status")
            if (status == "in_progress") inProgress++

            validated.add(TodoItem(content, status, active))
        }

        if (inProgress > 1)
            throw IllegalArgumentException("Only one task can be in_progress")

        items.clear()
        items.addAll(validated.take(20))
        return render()
    }

    fun render(): String {
        if (items.isEmpty()) return "No todos."
        val lines = items.joinToString("\n") { t ->
            val mark = when (t.status) {
                "completed" -> "[x]"
                "in_progress" -> "[>]"
                else -> "[ ]"
            }
            "$mark ${t.content}"
        }
        val done = items.count { it.status == "completed" }
        return "$lines\n($done/${items.size} done)"
    }
}

val TODO = TodoManager()

// =============================================================================
// Skills Registry (loaded eagerly, content loaded on demand)
// =============================================================================

val SKILLS_DIR: File = File(WORKDIR, "skills")
val SKILLS: SkillLoader = SkillLoader(SKILLS_DIR)

// =============================================================================
// System Prompt
// =============================================================================

val SYSTEM: String = """
You are a coding agent at ${WORKDIR.absolutePath}.

Loop: plan -> act with tools -> report.

**Skills available** (invoke with Skill tool when task matches):
${SKILLS.getDescriptions()}

**Subagents available** (invoke with Task tool for focused subtasks):
${getAgentDescriptions()}

Rules:
- Use Skill tool IMMEDIATELY when a task matches a skill description
- Use Task tool for subtasks that need focused exploration or implementation
- Use TodoWrite to track multi-step work
- Prefer tools over prose. Act, don't just explain.
- After finishing, summarize what changed.
""".trimIndent()

// =============================================================================
// Tool Definitions
// =============================================================================

fun baseToolJson(): JSONArray {
    val tools = JSONArray()

    tools.put(JSONObject().apply {
        put("name", "bash")
        put("description", "Run shell command.")
        put("input_schema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("command", JSONObject().apply { put("type", "string") })
            })
            put("required", JSONArray(listOf("command")))
        })
    })

    tools.put(JSONObject().apply {
        put("name", "read_file")
        put("description", "Read file contents.")
        put("input_schema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("path", JSONObject().apply { put("type", "string") })
                put("limit", JSONObject().apply { put("type", "integer") })
            })
            put("required", JSONArray(listOf("path")))
        })
    })

    tools.put(JSONObject().apply {
        put("name", "write_file")
        put("description", "Write to file.")
        put("input_schema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("path", JSONObject().apply { put("type", "string") })
                put("content", JSONObject().apply { put("type", "string") })
            })
            put("required", JSONArray(listOf("path", "content")))
        })
    })

    tools.put(JSONObject().apply {
        put("name", "edit_file")
        put("description", "Replace text in file.")
        put("input_schema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("path", JSONObject().apply { put("type", "string") })
                put("old_text", JSONObject().apply { put("type", "string") })
                put("new_text", JSONObject().apply { put("type", "string") })
            })
            put("required", JSONArray(listOf("path", "old_text", "new_text")))
        })
    })

    tools.put(JSONObject().apply {
        put("name", "TodoWrite")
        put("description", "Update task list.")
        put("input_schema", JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("items", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().apply {
                        put("type", "object")
                        put("properties", JSONObject().apply {
                            put("content", JSONObject().apply { put("type", "string") })
                            put("status", JSONObject().apply {
                                put("type", "string")
                                put("enum", JSONArray(listOf("pending", "in_progress", "completed")))
                            })
                            put("activeForm", JSONObject().apply { put("type", "string") })
                        })
                        put("required", JSONArray(listOf("content", "status", "activeForm")))
                    })
                })
            })
            put("required", JSONArray(listOf("items")))
        })
    })

    return tools
}

fun taskToolJson(): JSONObject = JSONObject().apply {
    put("name", "Task")
    put("description", """Spawn a subagent for a focused subtask.

Subagents run in ISOLATED context - they don't see parent's history.
Use this to keep the main conversation clean.

Agent types:
${getAgentDescriptions()}

Example uses:
- Task(explore): "Find all files using the auth module"
- Task(plan): "Design a migration strategy for the database"
- Task(code): "Implement the user registration form"
""")
    put("input_schema", JSONObject().apply {
        put("type", "object")
        put("properties", JSONObject().apply {
            put("description", JSONObject().apply {
                put("type", "string")
                put("description", "Short task name (3-5 words) for progress display")
            })
            put("prompt", JSONObject().apply {
                put("type", "string")
                put("description", "Detailed instructions for the subagent")
            })
            put("agent_type", JSONObject().apply {
                put("type", "string")
                put("enum", JSONArray(AGENT_TYPES.keys.toList()))
                put("description", "Type of agent to spawn")
            })
        })
        put("required", JSONArray(listOf("description", "prompt", "agent_type")))
    })
}

// NEW: Skill tool for loading domain knowledge on demand.
fun skillToolJson(): JSONObject = JSONObject().apply {
    put("name", "Skill")
    put("description", """Load a skill to gain specialized knowledge for a task.

Available skills:
${SKILLS.getDescriptions()}

When to use:
- IMMEDIATELY when user task matches a skill description
- Before attempting domain-specific work

The skill content will be injected into the conversation, giving you
detailed instructions and access to resources.""")
    put("input_schema", JSONObject().apply {
        put("type", "object")
        put("properties", JSONObject().apply {
            put("skill", JSONObject().apply {
                put("type", "string")
                put("description", "Name of the skill to load")
            })
        })
        put("required", JSONArray(listOf("skill")))
    })
}

fun allToolsJson(): JSONArray {
    val arr = baseToolJson()
    arr.put(taskToolJson())
    arr.put(skillToolJson())
    return arr
}

fun getToolsForAgent(agentType: String): JSONArray {
    val config = AGENT_TYPES[agentType] ?: return baseToolJson()
    val allowed = config.tools  // null means all
    if (allowed == null) return baseToolJson()
    val base = baseToolJson()
    val filtered = JSONArray()
    for (i in 0 until base.length()) {
        val tool = base.getJSONObject(i)
        if (tool.getString("name") in allowed) {
            filtered.put(tool)
        }
    }
    return filtered
}

// =============================================================================
// Tool Implementations
// =============================================================================

fun safePath(p: String): File {
    val path = File(WORKDIR, p).normalize().absoluteFile
    if (!path.absolutePath.startsWith(WORKDIR.absolutePath))
        throw IllegalArgumentException("Path escapes workspace: $p")
    return path
}

fun runBash(cmd: String): String {
    val dangerous = listOf("rm -rf /", "sudo", "shutdown")
    if (dangerous.any { cmd.contains(it) })
        return "Error: Dangerous command"
    return try {
        val proc = ProcessBuilder("bash", "-c", cmd)
            .directory(WORKDIR)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText().trim()
        val exitCode = proc.waitFor()
        val result = if (output.isEmpty()) "(no output)" else output
        if (exitCode != 0) "Exit $exitCode: $result" else result
    } catch (e: Exception) {
        "Error: ${e.message}"
    }
}

fun runRead(path: String, limit: Int? = null): String {
    return try {
        val file = safePath(path)
        val lines = file.readLines()
        val result = if (limit != null) lines.take(limit) else lines
        result.joinToString("\n")
    } catch (e: Exception) {
        "Error: ${e.message}"
    }
}

fun runWrite(path: String, content: String): String {
    return try {
        val file = safePath(path)
        file.parentFile.mkdirs()
        file.writeText(content)
        "Wrote ${content.length} bytes to $path"
    } catch (e: Exception) {
        "Error: ${e.message}"
    }
}

fun runEdit(path: String, oldText: String, newText: String): String {
    return try {
        val file = safePath(path)
        val text = file.readText()
        if (oldText !in text)
            return "Error: Text not found in $path"
        file.writeText(text.replace(oldText, newText, ignoreCase = false))
        "Edited $path"
    } catch (e: Exception) {
        "Error: ${e.message}"
    }
}

fun runTodo(items: JSONArray): String {
    return try {
        val list = mutableListOf<JSONObject>()
        for (i in 0 until items.length()) {
            list.add(items.getJSONObject(i))
        }
        TODO.update(list)
    } catch (e: Exception) {
        "Error: ${e.message}"
    }
}

fun runSkill(skillName: String): String {
    val content = SKILLS.getSkillContent(skillName)
        ?: return "Error: Unknown skill '$skillName'. Available: ${SKILLS.listSkills().joinToString(", ").ifEmpty { "none" }}"

    return """<skill-loaded name="$skillName">
$content
</skill-loaded>

Follow the instructions in the skill above to complete the user's task."""
}

// =============================================================================
// Ollama API Client
// =============================================================================

fun callOllama(
    system: String,
    messages: JSONArray,
    tools: JSONArray,
    maxTokens: Int = 8000,
): JSONObject {
    val baseUrl = BASE_URL ?: ""
    val url = "$baseUrl/v1/messages"

    val body = JSONObject().apply {
        put("model", MODEL)
        put("system", system)
        put("messages", messages)
        put("tools", tools)
        put("max_tokens", maxTokens)
    }

    val request = HttpRequest.newBuilder()
        .uri(URI.create(url))
        .header("Content-Type", "application/json")
        .header("Authorization", "Bearer $API_KEY")

        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
        .build()

    val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
    val json = JSONObject(response.body())

    if (response.statusCode() != 200) {
        throw RuntimeException("API error ${response.statusCode()}: ${json.optString("error", response.body())}")
    }

    return json
}

// =============================================================================
// Subagent Execution
// =============================================================================

fun runTask(description: String, prompt: String, agentType: String): String {
    if (agentType !in AGENT_TYPES)
        return "Error: Unknown agent type '$agentType'"

    val config = AGENT_TYPES[agentType]!!

    val subSystem = """You are a $agentType subagent at ${WORKDIR.absolutePath}.

${config.prompt}

Complete the task and return a clear, concise summary."""

    val subTools = getToolsForAgent(agentType)
    val subMessages = JSONArray().apply {
        put(JSONObject().apply {
            put("role", "user")
            put("content", prompt)
        })
    }

    print("  [$agentType] $description")
    val start = System.currentTimeMillis()
    var toolCount = 0

    while (true) {
        val response = callOllama(subSystem, subMessages, subTools)

        val stopReason = response.optString("stop_reason", "")
        val content = response.getJSONArray("content")

        if (stopReason != "tool_use") {
            val elapsed = (System.currentTimeMillis() - start) / 1000.0
            print("\r  [$agentType] $description - done ($toolCount tools, ${"%.1f".format(elapsed)}s)\n")

            for (i in 0 until content.length()) {
                val block = content.getJSONObject(i)
                if (block.optString("type") == "text") {
                    return block.getString("text")
                }
            }
            return "(subagent returned no text)"
        }

        val toolCalls = mutableListOf<JSONObject>()
        for (i in 0 until content.length()) {
            val block = content.getJSONObject(i)
            if (block.optString("type") == "tool_use") {
                toolCalls.add(block)
            }
        }

        val results = JSONArray()
        for (tc in toolCalls) {
            toolCount++
            val toolName = tc.getString("name")
            val toolInput = tc.getJSONObject("input")
            val output = executeTool(toolName, toolInput)
            results.put(JSONObject().apply {
                put("type", "tool_result")
                put("tool_use_id", tc.getString("id"))
                put("content", output)
            })

            val elapsed = (System.currentTimeMillis() - start) / 1000.0
            print("\r  [$agentType] $description ... $toolCount tools, ${"%.1f".format(elapsed)}s")
        }

        subMessages.put(JSONObject().apply {
            put("role", "assistant")
            put("content", content)
        })
        subMessages.put(JSONObject().apply {
            put("role", "user")
            put("content", results)
        })
    }
}

fun executeTool(name: String, args: JSONObject): String {
    return when (name) {
        "bash" -> runBash(args.getString("command"))
        "read_file" -> runRead(args.getString("path"), args.optInt("limit", -1).let { if (it < 0) null else it })
        "write_file" -> runWrite(args.getString("path"), args.getString("content"))
        "edit_file" -> runEdit(args.getString("path"), args.getString("old_text"), args.getString("new_text"))
        "TodoWrite" -> runTodo(args.getJSONArray("items"))
        "Task" -> runTask(args.getString("description"), args.getString("prompt"), args.getString("agent_type"))
        "Skill" -> runSkill(args.getString("skill"))
        else -> "Unknown tool: $name"
    }
}

// =============================================================================
// Main Agent Loop
// =============================================================================

fun agentLoop(messages: JSONArray, onOutput: (String) -> Unit = { print(it) }): JSONArray {
    while (true) {
        val response = callOllama(SYSTEM, messages, allToolsJson())

        val stopReason = response.optString("stop_reason", "")
        val content = response.getJSONArray("content")

        val toolCalls = mutableListOf<JSONObject>()
        for (i in 0 until content.length()) {
            val block = content.getJSONObject(i)
            if (block.optString("type") == "text") {
                onOutput(block.getString("text") + "\n")
            }
            if (block.optString("type") == "tool_use") {
                toolCalls.add(block)
            }
        }

        if (stopReason != "tool_use") {
            messages.put(JSONObject().apply {
                put("role", "assistant")
                put("content", content)
            })
            return messages
        }

        val results = JSONArray()
        for (tc in toolCalls) {
            val toolName = tc.getString("name")
            val toolInput = tc.getJSONObject("input")

            if (toolName == "Task") {
                onOutput("\n> Task: ${toolInput.optString("description", "subtask")}\n")
            } else if (toolName == "Skill") {
                onOutput("\n> Loading skill: ${toolInput.optString("skill", "?")}\n")
            } else {
                onOutput("\n> $toolName\n")
            }

            val output = executeTool(toolName, toolInput)

            when (toolName) {
                "Task" -> { /* no preview */ }
                "Skill" -> onOutput("  Skill loaded (${output.length} chars)\n")
                else -> {
                    val preview = if (output.length > 200) output.take(200) + "..." else output
                    onOutput("  $preview\n")
                }
            }

            results.put(JSONObject().apply {
                put("type", "tool_result")
                put("tool_use_id", tc.getString("id"))
                put("content", output)
            })
        }

        messages.put(JSONObject().apply {
            put("role", "assistant")
            put("content", content)
        })
        messages.put(JSONObject().apply {
            put("role", "user")
            put("content", results)
        })
    }
}

// =============================================================================
// Main REPL
// =============================================================================

fun main() {
    if (API_KEY.isEmpty()) {
        System.err.println("Error: API_KEY environment variable not set")
        System.exit(1)
    }

    println("Mini Iceja Code v0 (with Subagents and Skills) - ${WORKDIR.absolutePath}")
    println("Skills: ${SKILLS.listSkills().joinToString(", ").ifEmpty { "none" }}")
    println("Agent types: ${AGENT_TYPES.keys.joinToString(", ")}")
    println("Type 'exit' to quit.\n")

    val history = JSONArray()
    val scanner = Scanner(System.`in`)

    while (true) {
        print("You: ")
        val userInput = scanner.nextLine().trim()

        if (userInput.isEmpty() || userInput.lowercase() in listOf("exit", "quit", "q"))
            break

        history.put(JSONObject().apply {
            put("role", "user")
            put("content", userInput)
        })

        try {
            agentLoop(history)
        } catch (e: Exception) {
            println("Error: ${e.message}")
            e.printStackTrace()
        }

        println()
    }
}
