package flow

import com.intellij.psi.*
import com.intellij.psi.search.*
import com.intellij.openapi.progress.ProgressManager

fun methods(root: PsiMethod): List<PsiMethod> {
    val project = root.project
    val manager = PsiManager.getInstance(project)
    return FilenameIndex.getAllFilesByExt(project,"java",GlobalSearchScope.projectScope(project)).flatMap { file ->
        ProgressManager.checkCanceled()
        val java = manager.findFile(file) as? PsiJavaFile
        java?.classes.orEmpty().flatMap { listOf(it) + it.innerClasses }.flatMap { it.methods.toList() }
    }
}

fun stateFlow(root: PsiMethod): Step {
    val nodes = mutableListOf<Step>()
    for (method in methods(root)) {
        val calls = mutableListOf<PsiMethodCallExpression>()
        method.body?.accept(object: JavaRecursiveElementWalkingVisitor() {
            override fun visitMethodCallExpression(expression: PsiMethodCallExpression) {
                super.visitMethodCallExpression(expression)
                calls.add(expression)
            }
        })
        for (call in calls) {
            val name = call.methodExpression.referenceName ?: continue
            if (name in listOf("sendEvent","sendEventCollect","start","stop","initial","state","end","states")) {
                nodes.add(Step(call.methodExpression.referenceName + call.argumentList.text,call.pointer(),
                    method.identity() + "\n" + call.source() + "\n" + call.text,kind="State?",key=method.identity()))
            }
            if (name !in listOf("withExternal","withLocal","withInternal","withChoice","withJunction","withHistory")) continue
            val chain = generateSequence(call) { it.parent?.parent as? PsiMethodCallExpression }
                .takeWhile { it == call || it.methodExpression.referenceName != "and" }.toList()
            val args = chain.associate { it.methodExpression.referenceName to it.argumentList.text.removeSurrounding("(",")") }
            val actions = chain.filter { it.methodExpression.referenceName in listOf("guard","action","first","then","last") }
                .map { item ->
                    val target = (item.argumentList.expressions.firstOrNull() as? PsiCallExpression)?.resolveMethod()
                    Step(item.methodExpression.referenceName + item.argumentList.text,item.pointer(),item.source(),
                        target?.let { listOf(Calls().trace(it)) }.orEmpty(),"Callback",method.identity())
                }
            nodes.add(Step("${args["source"] ?: "?"} → ${args["target"] ?: "?"} · ${args["event"] ?: name}",
                call.pointer(),method.identity() + "\n" + call.source() + "\n" + chain.last().text,
                actions,name,method.identity()))
        }
    }
    return Step("Возможные переходы проекта",root.pointer(),root.identity(),nodes,"State Machine")
}

fun scopeTransitions(graph: Step, state: Step): Step {
    val reachable = hashSetOf<String>()
    fun collect(step: Step) {
        reachable.add(step.key)
        step.children.forEach(::collect)
    }
    collect(graph)
    val (linked,other) = state.children.partition { it.key in reachable }
    val sections = buildList {
        if (linked.isNotEmpty()) add(state.copy(label="В методах маршрута",children=linked))
        if (other.isNotEmpty()) add(state.copy(label="Остальные кандидаты проекта",children=other))
    }
    return state.copy(children=sections)
}
