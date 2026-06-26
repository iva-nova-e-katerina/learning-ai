package com.iceja

/**
 * Depth-First Search (DFS) - Graph Traversal Algorithm
 *
 * DFS explores a graph by going as deep as possible along each branch
 * before backtracking. Uses a stack (or recursion) to track the path.
 *
 * Time Complexity: O(V + E) where V = vertices, E = edges
 * Space Complexity: O(V) for the visited set and recursion stack
 */

/**
 * Represents a graph using an adjacency list.
 */
class Graph(private val numVertices: Int) {
    private val adjList: MutableList<MutableList<Int>> = MutableList(numVertices) { mutableListOf() }

    /**
     * Add an undirected edge between vertices u and v.
     */
    fun addEdge(u: Int, v: Int) {
        require(u in 0 until numVertices) { "Vertex $u out of range" }
        require(v in 0 until numVertices) { "Vertex $v out of range" }
        adjList[u].add(v)
        adjList[v].add(u)
    }

    /**
     * Add a directed edge from vertex u to vertex v.
     */
    fun addDirectedEdge(u: Int, v: Int) {
        require(u in 0 until numVertices) { "Vertex $u out of range" }
        require(v in 0 until numVertices) { "Vertex $v out of range" }
        adjList[u].add(v)
    }

    /**
     * DFS traversal starting from a given vertex.
     * Returns the order of visited vertices.
     *
     * Uses recursion (implicit stack).
     */
    fun dfsRecursive(start: Int): List<Int> {
        require(start in 0 until numVertices) { "Start vertex $start out of range" }
        val visited = BooleanArray(numVertices)
        val result = mutableListOf<Int>()

        fun dfs(v: Int) {
            visited[v] = true
            result.add(v)
            for (neighbor in adjList[v]) {
                if (!visited[neighbor]) {
                    dfs(neighbor)
                }
            }
        }

        dfs(start)
        return result
    }

    /**
     * DFS traversal using an explicit stack (iterative).
     * Returns the order of visited vertices.
     */
    fun dfsIterative(start: Int): List<Int> {
        require(start in 0 until numVertices) { "Start vertex $start out of range" }
        val visited = BooleanArray(numVertices)
        val result = mutableListOf<Int>()
        val stack = ArrayDeque<Int>()

        stack.addLast(start)

        while (stack.isNotEmpty()) {
            val v = stack.removeLast()
            if (!visited[v]) {
                visited[v] = true
                result.add(v)
                // Add neighbors in reverse order to maintain same order as recursive
                for (neighbor in adjList[v].reversed()) {
                    if (!visited[neighbor]) {
                        stack.addLast(neighbor)
                    }
                }
            }
        }

        return result
    }

    /**
     * Check if there's a path between two vertices using DFS.
     */
    fun hasPath(from: Int, to: Int): Boolean {
        require(from in 0 until numVertices) { "Vertex $from out of range" }
        require(to in 0 until numVertices) { "Vertex $to out of range" }
        val visited = BooleanArray(numVertices)

        fun dfs(v: Int): Boolean {
            if (v == to) return true
            visited[v] = true
            for (neighbor in adjList[v]) {
                if (!visited[neighbor]) {
                    if (dfs(neighbor)) return true
                }
            }
            return false
        }

        return dfs(from)
    }

    /**
     * Find all connected components using DFS.
     * Returns a list of components, where each component is a list of vertices.
     */
    fun findConnectedComponents(): List<List<Int>> {
        val visited = BooleanArray(numVertices)
        val components = mutableListOf<List<Int>>()

        for (v in 0 until numVertices) {
            if (!visited[v]) {
                val component = mutableListOf<Int>()
                fun dfs(v: Int) {
                    visited[v] = true
                    component.add(v)
                    for (neighbor in adjList[v]) {
                        if (!visited[neighbor]) {
                            dfs(neighbor)
                        }
                    }
                }
                dfs(v)
                components.add(component)
            }
        }

        return components
    }

    /**
     * Detect if the graph contains a cycle using DFS.
     */
    fun hasCycle(): Boolean {
        val visited = BooleanArray(numVertices)

        fun dfs(v: Int, parent: Int): Boolean {
            visited[v] = true
            for (neighbor in adjList[v]) {
                if (!visited[neighbor]) {
                    if (dfs(neighbor, v)) return true
                } else if (neighbor != parent) {
                    // Found a back edge -> cycle exists
                    return true
                }
            }
            return false
        }

        for (v in 0 until numVertices) {
            if (!visited[v]) {
                if (dfs(v, -1)) return true
            }
        }
        return false
    }

    /**
     * Topological sort using DFS (only for Directed Acyclic Graphs).
     * Returns vertices in topological order.
     */
    fun topologicalSort(): List<Int> {
        val visited = BooleanArray(numVertices)
        val result = ArrayDeque<Int>()

        fun dfs(v: Int) {
            visited[v] = true
            for (neighbor in adjList[v]) {
                if (!visited[neighbor]) {
                    dfs(neighbor)
                }
            }
            result.addFirst(v)
        }

        for (v in 0 until numVertices) {
            if (!visited[v]) {
                dfs(v)
            }
        }

        return result.toList()
    }

    override fun toString(): String {
        val sb = StringBuilder("Graph ($numVertices vertices):\n")
        for (v in 0 until numVertices) {
            sb.append("  $v -> ${adjList[v].joinToString(", ")}\n")
        }
        return sb.toString()
    }
}

/**
 * Run DFS examples and print results.
 */
fun dfsDemo() {
    println("=== DFS (Depth-First Search) Demo ===\n")

    // Example 1: Simple undirected graph
    println("Example 1: Simple undirected graph")
    println("  Graph: 0-1-2-3, 0-4")
    val g1 = Graph(5)
    g1.addEdge(0, 1)
    g1.addEdge(1, 2)
    g1.addEdge(2, 3)
    g1.addEdge(0, 4)
    println(g1)
    println("  DFS Recursive from 0: ${g1.dfsRecursive(0)}")
    println("  DFS Iterative from 0: ${g1.dfsIterative(0)}")
    println("  Path 0->3 exists: ${g1.hasPath(0, 3)}")
    println("  Path 0->5 (invalid): N/A (out of range)")
    println()

    // Example 2: Disconnected graph
    println("Example 2: Disconnected graph")
    val g2 = Graph(7)
    g2.addEdge(0, 1)
    g2.addEdge(1, 2)
    g2.addEdge(3, 4)
    g2.addEdge(5, 6)
    println(g2)
    println("  Connected components: ${g2.findConnectedComponents()}")
    println("  Path 0->3 exists: ${g2.hasPath(0, 3)}")
    println()

    // Example 3: Cycle detection
    println("Example 3: Cycle detection")
    val g3 = Graph(4)
    g3.addEdge(0, 1)
    g3.addEdge(1, 2)
    g3.addEdge(2, 0)  // creates a cycle
    g3.addEdge(2, 3)
    println(g3)
    println("  Has cycle: ${g3.hasCycle()}")

    val g4 = Graph(4)
    g4.addEdge(0, 1)
    g4.addEdge(1, 2)
    g4.addEdge(2, 3)
    println(g4)
    println("  Has cycle (tree): ${g4.hasCycle()}")
    println()

    // Example 4: Topological sort (DAG)
    println("Example 4: Topological sort (DAG)")
    val g5 = Graph(6)
    g5.addDirectedEdge(5, 2)
    g5.addDirectedEdge(5, 0)
    g5.addDirectedEdge(4, 0)
    g5.addDirectedEdge(4, 1)
    g5.addDirectedEdge(2, 3)
    g5.addDirectedEdge(3, 1)
    println(g5)
    println("  Topological order: ${g5.topologicalSort()}")
}
