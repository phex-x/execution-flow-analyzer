package flow

import com.intellij.psi.*
import com.intellij.psi.search.GlobalSearchScope


private val sourceLine = Regex("""([\w.$]+)\.[\w$]+\([^:]+:(\d+)\)""")

fun observedTree(root: PsiMethod, events: List<Event>, mode: Int): Step {
    val project = root.project
    val facade = JavaPsiFacade.getInstance(project)
    val scope = GlobalSearchScope.projectScope(project)
    val cache = mutableMapOf<String,PsiMethod?>()
    fun source(event: Event): PsiElement? {
        val frame = sourceLine.find(event.data)
        val className = frame?.groupValues?.get(1) ?: event.method.substringBefore('(').substringBeforeLast('.')
        val owner = facade.findClass(className.substringBefore('$'),scope) ?: return null
        val row = frame?.groupValues?.get(2)?.toIntOrNull()
        if (row != null) {
            val file = owner.containingFile
            val doc = file.viewProvider.document
            if (doc != null && row in 1..doc.lineCount) return file.findElementAt(doc.getLineStartOffset(row-1))
        }
        return cache.getOrPut(event.method) { owner.methods.firstOrNull { it.identity() == event.method } }
    }
    fun row(event: Event,children: List<Step> = emptyList()): Step {
        val element = source(event)
        val label = when(event.operation) {
            "ENTER" -> event.method
            "notifyStateChanged" -> "✓ ${event.data}"
            "AFTER_GUARD FALSE" -> "Отклонено · ${event.data}"
            else -> event.operation + " " + event.data
        }
        return Step(label,(element ?: root).pointer(),event.toString()+"\n"+element?.source().orEmpty(),
            children,if (element == null) "Runtime" else event.operation,event.method)
    }
    val calls = events.filter { it.operation == "ENTER" }.groupBy { it.parent }
    val bySpan = events.groupBy { it.span }
    fun call(event: Event, depth: Int): Step {
        val children = if (depth >= 80) emptyList() else calls[event.span].orEmpty().map { call(it,depth+1) }
        return row(event,children).copy(detail=bySpan[event.span].orEmpty().joinToString("\n"))
    }
    val groups = when (mode) {
        4 -> calls["0"].orEmpty().map { call(it,0) }
        5 -> events.filter { it.operation !in setOf("ENTER","EXIT") }.groupBy { it.trace }.map { (id,items) ->
            Step("Trace $id",root.pointer(),"${items.size} событий",items.map { row(it) },"Runtime")
        }
        else -> events.filter { " key=" in it.data }.groupBy { it.data.substringBefore(" old=").substringBefore(" read=").substringBefore("  ") }
            .map { (key,items) -> Step(key,root.pointer(),items.joinToString("\n"),items.map { row(it) },"History") }
    }
    return Step("Загруженная трасса",root.pointer(),"${events.size} событий",groups,"Runtime")
}
