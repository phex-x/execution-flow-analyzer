package flow

import com.intellij.psi.PsiMethod

/** Compare caller/callee pairs. Repeated call sites sharing a pair remain ambiguous. */
fun comparison(root: PsiMethod, graph: Step, events: List<Event>): Step {
    val entries = events.filter { it.operation == "ENTER" }
    val calls = entries.associateBy { it.span }
    val byEdge = entries.groupBy { calls[it.parent]?.method to it.method }
    val matched = hashSetOf<String>()
    val errors = events.filter { it.operation == "ERROR" }.mapTo(hashSetOf()) { it.span }
    fun visit(step: Step, parent: String?): Step {
        val hits = if (parent == null) entries.filter { it.method == step.key }
            else byEdge[parent to step.key].orEmpty()
        val state = when {
            step.key.isBlank() -> "Без сигнатуры"
            hits.isEmpty() -> "Не наблюдался"
            hits.any { it.span in errors } -> "Ошибка"
            else -> "Вызов обнаружен"
        }
        hits.forEach { matched.add(it.span) }
        return step.copy(label="$state · ${step.label}",
            detail=step.detail+"\n"+hits.take(40).joinToString("\n"),
            children=step.children.map { visit(it,step.key) })
    }
    val compared = visit(graph,null)
    val extra = entries.filter { it.span !in matched }
    val additional = extra.groupBy { it.method }.map { (method,hits) ->
        Step(method,root.pointer(),hits.take(40).joinToString("\n"),kind="Runtime",key=method)
    }
    return Step("Сравнение · ${entries.size} входов",root.pointer(),
        "Сопоставление по сигнатурам вызывающего и вызванного методов. Несколько мест одного вызова могут совпасть.",
        listOf(compared,Step("Вне найденных связей · ${extra.size}",root.pointer(),"",additional,"Runtime")),"Runtime")
}
