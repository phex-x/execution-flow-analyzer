package flow

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.util.concurrency.AppExecutorUtil
import javax.swing.*
import javax.swing.tree.*
import java.awt.BorderLayout

class FlowWindow : ToolWindowFactory {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val manager = toolWindow.contentManager
        val panel = panel(project.name)
        val endpoints = JComboBox<Endpoint>()
        val refresh = JButton("Обновить")
        val cache = AnalysisCache()
        val find = JTextField(14)
        val cancel = JButton("Отмена")
        var pending: java.util.concurrent.Future<*>? = null
        cancel.addActionListener { pending?.cancel(true) }
        val views = JComboBox(arrayOf("Call Graph","Data Flow","State Flow","ExtendedState","Runtime Calls","Runtime State","Runtime Keys","Сравнение"))
        val tree = JTree(DefaultMutableTreeNode("Выберите endpoint"))
        val details = JTextArea(10,32).apply { isEditable = false; lineWrap = true }
        val controls = JPanel().apply { add(endpoints); add(views); add(refresh); add(cancel); add(JLabel("Поиск")); add(find) }
        panel.add(JScrollPane(controls,JScrollPane.VERTICAL_SCROLLBAR_NEVER,JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED), BorderLayout.NORTH)
        var runtime = emptyList<Event>()
        val cards = JTabbedPane().apply {
            addTab("Граф",JScrollPane(FlowCanvas(tree)))
            addTab("Дерево",JScrollPane(tree))
        }
        val center = JSplitPane(JSplitPane.HORIZONTAL_SPLIT,cards,JScrollPane(details)).apply { resizeWeight = .65 }
        lateinit var update: () -> Unit
        val timeline = RuntimePanel(project) {
            runtime = it
            update()
        }
        panel.add(JSplitPane(JSplitPane.VERTICAL_SPLIT,center,timeline).apply { resizeWeight = .7 })
        var selectedMethod = ""
        fun analyze() {
            val endpoint = endpoints.selectedItem as? Endpoint ?: return
            val mode = views.selectedIndex
            val events = runtime
            val observed = if (mode <= 1) events.groupBy { it.method } else emptyMap()
            pending?.cancel(true)
            pending = ReadAction.nonBlocking<Step?> {
                endpoint.method.element?.let { method ->
                    if (mode == 7) return@let comparison(method,cache.analyze(method,0),events)
                    if (mode >= 4) return@let observedTree(method,events,mode)
                    cache.analyze(method,mode)
                }
            }.inSmartMode(project).expireWith(project).coalesceBy(tree)
                .finishOnUiThread(ModalityState.any()) { step ->
                    if (step != null && endpoint == endpoints.selectedItem && mode == views.selectedIndex) {
                        val root = branch(step,observed)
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
            val match = root.preorderEnumeration().asSequence().filterIsInstance<Branch>()
                .firstOrNull { it.toString().contains(find.text,true) }
            if (match != null) {
                val path = TreePath(match.path)
                tree.selectionPath = path
                tree.scrollPathToVisible(path)
            }
        }
        update = ::analyze
        endpoints.addActionListener { selectedMethod = ""; analyze() }
        views.addActionListener { analyze() }
        tree.addTreeSelectionListener {
            val step = (tree.lastSelectedPathComponent as? Branch)?.step ?: return@addTreeSelectionListener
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
        refresh.addActionListener {
            pending?.cancel(true)
            pending = ReadAction.nonBlocking<List<Endpoint>> { Scanner(project).scan() }
                .inSmartMode(project).expireWith(project).coalesceBy(endpoints)
                .finishOnUiThread(ModalityState.any()) {
                    endpoints.model = DefaultComboBoxModel(it.toTypedArray())
                    analyze()
                }.submit(AppExecutorUtil.getAppExecutorService())
        }
        manager.addContent(manager.factory.createContent(panel, "", false))
        refresh.doClick(0)
    }

    private class Branch(val step: Step): DefaultMutableTreeNode("[${step.kind}] ${step.label}")
    private fun branch(step: Step, observed: Map<String,List<Event>>): Branch {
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
