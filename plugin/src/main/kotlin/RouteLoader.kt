package flow

import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.project.Project
import com.intellij.util.concurrency.AppExecutorUtil
import java.util.concurrent.Future
import javax.swing.*
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

internal class RouteNode(val index: Int, title: String) : DefaultMutableTreeNode(title) {
    var step: Step? = null
}

internal class RouteLoader(
    private val project: Project,
    private val tree: JTree,
    private val canvas: FlowCanvas,
    private val branch: (Step) -> DefaultMutableTreeNode
) {
    private var overview: ServiceOverview? = null
    private var job: Future<*>? = null
    private val delay = Timer(90) { loadVisible() }.apply { isRepeats = false }
    private var generation = 0

    fun stop() {
        generation++
        delay.stop()
        job?.cancel(true)
        job = null
        overview = null
    }

    fun show(routes: ServiceOverview, selected: Int) {
        stop()
        overview = routes
        fun route(index: Int) = RouteNode(index,routes.endpoints[index].title)
        val root = if (selected >= 0) route(selected) else {
            DefaultMutableTreeNode("REST · ${routes.endpoints.size}").apply {
                for (index in routes.endpoints.indices) add(route(index))
            }
        }
        tree.model = DefaultTreeModel(root)
        schedule()
    }

    fun schedule() {
        if (overview != null && job == null) delay.restart()
    }

    private fun visibleNodes(): List<RouteNode> {
        val root = tree.model.root
        if (root is RouteNode) return listOf(root)
        if (canvas.isShowing) return canvas.visibleRoutes().filterIsInstance<RouteNode>()
        if (!tree.isShowing) return emptyList()
        val rect = tree.visibleRect
        val first = tree.getClosestRowForLocation(0,rect.y)
        val last = tree.getClosestRowForLocation(0,rect.y+rect.height)
        return (first..last).mapNotNull { tree.getPathForRow(it)?.lastPathComponent as? RouteNode }
    }

    private fun populate(node: RouteNode, step: Step) {
        node.step = step
        node.userObject = step.label
        step.children.forEach { node.add(branch(it)) }
        (tree.model as DefaultTreeModel).nodeStructureChanged(node)
    }

    fun search(query: String, select: (RouteNode) -> Unit) {
        val routes = overview ?: return
        val root = tree.model.root as DefaultMutableTreeNode
        val unloaded = root.preorderEnumeration().asSequence().filterIsInstance<RouteNode>()
            .filter { it.step == null }.associateBy { it.index }
        if (unloaded.isEmpty()) return
        delay.stop()
        job?.cancel(true)
        val ticket = ++generation
        fun matches(step: Step): Boolean = step.label.contains(query,true) ||
            step.kind.contains(query,true) || step.children.any { matches(it) }
        job = ReadAction.nonBlocking<Pair<Int,Step>?> {
            for (index in unloaded.keys) {
                val step = routes.loadRoutes(listOf(index))[index] ?: continue
                if (matches(step)) return@nonBlocking index to step
            }
            null
        }.inSmartMode(project).expireWith(project).coalesceBy(this)
            .finishOnUiThread(ModalityState.any()) { hit ->
                if (ticket != generation) return@finishOnUiThread
                job = null
                if (hit != null) {
                    val node = unloaded.getValue(hit.first)
                    populate(node,hit.second)
                    canvas.layoutGraph()
                    select(node)
                }
                schedule()
            }.submit(AppExecutorUtil.getAppExecutorService())
    }

    private fun loadVisible() {
        val routes = overview ?: return
        val batch = visibleNodes().filter { it.step == null }.take(3)
        if (batch.isEmpty()) return
        val indices = batch.map { it.index }
        val ticket = generation
        job = ReadAction.nonBlocking<Map<Int,Step>> { routes.loadRoutes(indices) }
            .inSmartMode(project).expireWith(project).coalesceBy(this)
            .finishOnUiThread(ModalityState.any()) { steps ->
                if (ticket != generation) return@finishOnUiThread
                job = null
                if (steps.isEmpty()) return@finishOnUiThread
                for (node in batch) steps[node.index]?.let { populate(node,it) }
                canvas.layoutGraph()
                schedule()
            }.submit(AppExecutorUtil.getAppExecutorService())
    }
}
