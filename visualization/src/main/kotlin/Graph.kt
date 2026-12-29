package flow

data class Node(val id: String, val label: String, val file: String, val line: Int)
data class Edge(val from: String, val to: String)
data class Graph(val nodes: List<Node>, val edges: List<Edge>)
