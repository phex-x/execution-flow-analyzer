package flow

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModuleRootEvent
import com.intellij.openapi.roots.ModuleRootListener
import com.intellij.ProjectTopics
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.util.concurrency.AppExecutorUtil
import javax.swing.*
import javax.swing.tree.*
import java.awt.BorderLayout
import java.awt.event.HierarchyEvent

class FlowWindow : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val manager = toolWindow.contentManager
        val panel = panel(project.name)
        val endpoints = JComboBox<String>()
        var routes = ServiceOverview(emptyList())
        val refresh = JButton("Обновить")
        val cache = AnalysisCache()
        val find = JTextField(14)
        val cancel = JButton("Отмена")
        var pending: java.util.concurrent.Future<*>? = null
        val views = JComboBox(arrayOf("Сервисы","Call Graph","Data Flow","State Flow","ExtendedState","Runtime Calls","Runtime State","Runtime Keys","Сравнение"))
        val tree = JTree(DefaultMutableTreeNode("Поиск REST-маршрутов…"))
        val details = JTextArea(10,32).apply { isEditable = false; lineWrap = true }
        val controls = JPanel().apply { add(endpoints); add(views); add(refresh); add(cancel); add(JLabel("Поиск")); add(find) }
        panel.add(JScrollPane(controls,JScrollPane.VERTICAL_SCROLLBAR_NEVER,JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED), BorderLayout.NORTH)
        var runtime = emptyList<Event>()
        val canvas = FlowCanvas(tree)
        val loader = RouteLoader(project,tree,canvas) { branch(it,emptyMap()) }
        val cards = JTabbedPane().apply {
            addTab("Граф",JScrollPane(canvas).apply { viewport.addChangeListener { loader.schedule() } })
            addTab("Дерево",JScrollPane(tree).apply { viewport.addChangeListener { loader.schedule() } })
            addChangeListener { loader.schedule() }
        }
        val center = JSplitPane(JSplitPane.HORIZONTAL_SPLIT,cards,JScrollPane(details)).apply { resizeWeight = .65 }
        lateinit var update: () -> Unit
        val timeline = JPanel(BorderLayout()).apply { isVisible = false }
        val split = JSplitPane(JSplitPane.VERTICAL_SPLIT,center,timeline).apply { resizeWeight = .7 }
        split.dividerSize = 0
        panel.add(split)
        var selectedMethod = ""
        fun analyze() {
            val mode = views.selectedIndex - 1
            val dynamic = mode >= 4
            if (timeline.isVisible != dynamic) {
                if (dynamic && timeline.componentCount == 0) {
                    timeline.add(RuntimePanel(project) {
                        runtime = it
                        if (panel.isShowing) update()
                    })
                }
                timeline.isVisible = dynamic
                split.dividerSize = if (dynamic) 7 else 0
                split.setDividerLocation(if (dynamic) .65 else 1.0)
            }
            pending?.cancel(true)
            if (routes.endpoints.isEmpty()) return
            loader.stop()
            if (mode == -1) {
                val index = endpoints.selectedIndex - 1
                loader.show(routes,index)
                details.text = routes.endpoints.getOrNull(index)?.inputs?.joinToString("\n")
                    ?: "Маршрутов: ${routes.endpoints.size}\nСтатический анализ · до трёх уровней сервисов"
                return
            }
            if (endpoints.selectedIndex == 0) {
                endpoints.selectedIndex = 1
                return
            }
            val endpoint = routes.endpoints.getOrNull(endpoints.selectedIndex - 1) ?: return
            val events = runtime
            pending = ReadAction.nonBlocking<DefaultMutableTreeNode?> {
                endpoint.method.element?.let { method ->
                    val step = when {
                        mode == 7 -> comparison(method,cache.analyze(method,0),events)
                        mode >= 4 -> observedTree(method,events,mode)
                        else -> cache.analyze(method,mode)
                    }
                    val observed = if (mode <= 1) events.groupBy { it.method } else emptyMap()
                    branch(step,observed)
                }
            }.inSmartMode(project).expireWith(project).coalesceBy(tree)
                .finishOnUiThread(ModalityState.any()) { root ->
                    if (root != null && endpoint == routes.endpoints.getOrNull(endpoints.selectedIndex-1) && mode == views.selectedIndex-1) {
                        tree.model = DefaultTreeModel(root)
                        details.text = endpoint.inputs.joinToString("\n")
                        if (selectedMethod.isNotEmpty()) {
                            val match = root.preorderEnumeration().asSequence().filterIsInstance<Branch>()
                                .firstOrNull { it.step.key == selectedMethod }
                            if (match != null) {
                                tree.selectionPath = TreePath(match.path)
                                tree.scrollPathToVisible(tree.selectionPath)
                            }
                        }
                    }
                }.submit(AppExecutorUtil.getAppExecutorService())
        }
        find.addActionListener {
            val root = tree.model.root as DefaultMutableTreeNode
            val query = find.text.trim()
            if (query.isEmpty()) return@addActionListener
            fun selectMatch(node: DefaultMutableTreeNode): Boolean {
                val match = node.preorderEnumeration().asSequence().filterIsInstance<DefaultMutableTreeNode>()
                    .firstOrNull { it.toString().contains(query,true) } ?: return false
                val path = TreePath(match.path)
                tree.selectionPath = path
                tree.scrollPathToVisible(path)
                return true
            }
            if (!selectMatch(root) && views.selectedIndex == 0) loader.search(query) { selectMatch(it) }
        }
        update = ::analyze
        endpoints.addActionListener { selectedMethod = ""; analyze() }
        views.addActionListener {
            if (views.selectedIndex == 0 && endpoints.selectedIndex > 0) endpoints.selectedIndex = 0
            else analyze()
        }
        tree.addTreeSelectionListener {
            val step = when (val item = tree.lastSelectedPathComponent) {
                is Branch -> item.step
                is RouteNode -> item.step
                else -> null
            } ?: return@addTreeSelectionListener
            selectedMethod = step.key
            details.text = step.detail
            if (step.kind !in listOf("History","Runtime","Key")) {
                val element = step.location.element
                val file = element?.containingFile?.virtualFile
                if (element != null && file != null) {
                    com.intellij.openapi.fileEditor.OpenFileDescriptor(project,file,element.textOffset).navigate(false)
                }
            }
        }
        fun scan(force: Boolean) {
            if (!panel.isShowing || project.isDisposed) return
            loader.stop()
            pending?.cancel(true)
            details.text = "Поиск REST-маршрутов…"
            pending = ReadAction.nonBlocking<ServiceOverview> {
                if (force) refreshOverview(project) else serviceOverview(project)
            }
                .inSmartMode(project).expireWith(project).coalesceBy(endpoints)
                .finishOnUiThread(ModalityState.any()) {
                    val previous = endpoints.selectedItem
                    routes = it
                    if (it.endpoints.isEmpty()) {
                        endpoints.model = DefaultComboBoxModel()
                        tree.model = DefaultTreeModel(DefaultMutableTreeNode("REST-маршруты не найдены"))
                        details.text = "Проверьте исходники Java и зависимости Spring MVC."
                    } else {
                        val titles = listOf("Все маршруты") + it.endpoints.map { route -> route.title }
                        endpoints.model = DefaultComboBoxModel(titles.toTypedArray())
                        if (previous in titles && previous != titles.first()) endpoints.selectedItem = previous
                        else analyze()
                    }
                }.submit(AppExecutorUtil.getAppExecutorService())
        }
        val rescan = Timer(450) { scan(false) }.apply { isRepeats = false }
        fun stop() {
            rescan.stop()
            pending?.cancel(true)
            loader.stop()
        }
        cancel.addActionListener { stop() }
        refresh.addActionListener { rescan.stop(); scan(true) }
        panel.addHierarchyListener { event ->
            if (event.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong() != 0L) {
                if (panel.isShowing) rescan.restart() else {
                    stop()
                    cache.clear()
                    tree.model = DefaultTreeModel(DefaultMutableTreeNode("Поиск REST-маршрутов…"))
                }
            }
        }
        project.messageBus.connect(toolWindow.disposable).subscribe(ProjectTopics.PROJECT_ROOTS,
            object : ModuleRootListener {
                override fun rootsChanged(event: ModuleRootEvent) {
                    if (panel.isShowing) rescan.restart()
                }
            })
        manager.addContent(manager.factory.createContent(panel, "", false))
        if (panel.isShowing) rescan.restart()
    }

    private class Branch(val step: Step): DefaultMutableTreeNode("[${step.kind}] ${step.label}")
    private fun branch(step: Step, observed: Map<String,List<Event>>): Branch {
        com.intellij.openapi.progress.ProgressManager.checkCanceled()
        if (observed.isEmpty()) return Branch(step).apply {
            step.children.forEach { add(branch(it,observed)) }
        }
        val hits = observed[step.key].orEmpty()
        val mark = when {
            observed.isEmpty() || step.key.isBlank() -> ""
            hits.any { it.operation == "ERROR" } -> "⚠ "
            hits.isNotEmpty() -> "✓ "
            else -> "◇ "
        }
        val item = step.copy(label = mark + step.label, detail = step.detail + "\n" + hits.take(40).joinToString("\n"))
        return Branch(item).apply { step.children.forEach { add(branch(it,observed)) } }
    }

    fun panel(name: String) = JPanel(BorderLayout()).apply {
        add(JLabel("Проект · $name"), BorderLayout.NORTH)
    }
}
