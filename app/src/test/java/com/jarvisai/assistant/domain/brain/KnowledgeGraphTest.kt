package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class KnowledgeGraphTest {
    @Test fun add_edge_requires_known_nodes() {
        val graph = KnowledgeGraph()
        assertTrue(graph.addNode(GraphNode("a", "Alpha")))
        assertTrue(graph.addNode(GraphNode("b", "Beta")))
        assertTrue(graph.addEdge(GraphEdge("a", "b", "relatedTo")))
        assertEquals(1, graph.relatedTo("a").size)
        assertEquals(false, graph.addEdge(GraphEdge("a", "z", "x")))
    }

    @Test fun find_nodes_by_label() {
        val graph = KnowledgeGraph()
        graph.addNode(GraphNode("a", "Alpha"))
        graph.addNode(GraphNode("b", "Beta"))
        assertEquals(listOf(GraphNode("a", "Alpha")), graph.findNodesByLabel("alpha"))
    }
}
