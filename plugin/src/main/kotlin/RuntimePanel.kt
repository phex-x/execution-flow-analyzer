package flow

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import java.nio.file.Files
import javax.swing.*
import java.awt.BorderLayout

class RuntimePanel(private val project: Project, private val onEvents: (List<Event>) -> Unit) : JPanel(BorderLayout()) {
    private val rows = JList<Event>()
    private val tabs = JTabbedPane()
    private val duration = DurationChart { event ->
        tabs.selectedIndex = 0
        rows.setSelectedValue(event,true)
    }
    private val status = JLabel("Трассировка выключена")
    private val traces = JComboBox(arrayOf("Все вызовы"))
    private val search = JTextField(18)
    private var recorded = emptyList<Event>()
    private var last = project.getUserData(sessionKey)?.path

    init {
        val toggle = JToggleButton("Агент",project.getUserData(sessionKey) != null)
        val load = JButton("Прочитать трассу")
        add(JPanel().apply { add(toggle); add(load); add(traces); add(JLabel("Фильтр")); add(search); add(status) },BorderLayout.NORTH)
        tabs.addTab("Timeline",JScrollPane(rows))
        tabs.addTab("Длительность",JScrollPane(duration))
        add(tabs)
        toggle.addActionListener {
            if (!toggle.isSelected) {
                project.putUserData(sessionKey,null)
                status.text = "Отключено для новых запусков"
                return@addActionListener
            }
            val prefix = JTextField(25)
            val exclude = JTextField(25)
            val values = JCheckBox("Разрешаю запись чисел, enum и boolean")
            val objects = JCheckBox("Включая поля DTO приложения и элементы массивов")
            val fields = arrayOf("Пакет приложения, например demo.",prefix,"Исключить префикс",exclude,values,objects)
            if (JOptionPane.showConfirmDialog(this,fields,"Execution Flow",JOptionPane.OK_CANCEL_OPTION) != 0 ||
                !prefix.text.matches(Regex("[a-zA-Z_][a-zA-Z0-9_.]*"))) {
                toggle.isSelected = false
                return@addActionListener
            }
            try {
                val dir = Files.createTempDirectory("execution-flow-")
                javaClass.getResourceAsStream("/agent/execution-agent.jar")!!.use { Files.copy(it,dir.resolve("execution-agent.jar")) }
                val path = dir.resolve("trace.tsv")
                val mode = when {
                    !values.isSelected -> "masked"
                    objects.isSelected -> "objects"
                    else -> "values"
                }
                project.putUserData(sessionKey,Session("${prefix.text},$path,$mode,${exclude.text}",path))
                last = path
                status.text = "Запустите Java Application · $path"
            } catch (failure: Exception) {
                toggle.isSelected = false
                status.text = failure.message
            }
        }
        val open = JButton("Открыть TSV")
        tabs.addTab("Файл",JPanel().apply { add(open) })
        open.addActionListener {
            val chooser = JFileChooser()
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                last = chooser.selectedFile.toPath()
                tabs.selectedIndex = 0
                load.doClick(0)
            }
        }
        load.addActionListener {
            val path = last ?: return@addActionListener
            ApplicationManager.getApplication().executeOnPooledThread {
                val result = runCatching { Files.newBufferedReader(path).useLines(::events) }
                SwingUtilities.invokeLater {
                    if (!project.isDisposed) result.onSuccess {
                        recorded = it
                        val selection = traces.selectedItem
                        val ids = it.map { event -> event.trace }.distinct()
                        traces.model = DefaultComboBoxModel((listOf("Все вызовы") + ids).toTypedArray())
                        if (selection in ids) traces.selectedItem = selection
                        filter()
                        status.text = "${it.size} событий · $path"
                    }.onFailure { status.text = "Файл ещё недоступен · $path" }
                }
            }
        }
        traces.addActionListener { filter() }
        search.addActionListener { filter() }
    }

    private fun filter() {
        val selection = recorded.filter { traces.selectedIndex <= 0 || it.trace == traces.selectedItem }
        val visible = selection.filter { it.toString().contains(search.text,true) }
        rows.setListData(visible.toTypedArray())
        duration.display(selection)
        onEvents(selection)
    }
}
