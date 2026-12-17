package com.jarvisai.assistant.domain.brain

data class GraphNode(
    val id: String,
    val label: String
)

data class GraphEdge(
    val source: String,
    val target: String,
    val relation: String
)

/** A simple directed knowledge graph over string ids. */
class KnowledgeGraph {
    private val nodes = LinkedHashMap<String, GraphNode>()
    private val edges = ArrayList<GraphEdge>()

    fun addNode(node: GraphNode): Boolean = nodes.putIfAbsent(node.id, node) == null

    fun addEdge(edge: GraphEdge): Boolean {
        if (edge.source !in nodes || edge.target !in nodes) return false
        edges.add(edge)
        return true
    }

    fun findNodesByLabel(label: String): List<GraphNode> =
        nodes.values.filter { it.label.equals(label, ignoreCase = true) }

    fun relatedTo(nodeId: String): List<GraphEdge> = edges.filter { it.source == nodeId || it.target == nodeId }
}
