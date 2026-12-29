package flow

import com.intellij.psi.*
import com.intellij.psi.search.searches.ReferencesSearch


private fun variables(expression: PsiExpression?, visited: Set<PsiVariable> = emptySet()): Boolean {
    if (visited.size > 8) return false
    return when (expression) {
        is PsiReferenceExpression -> {
            val variable = expression.resolve() as? PsiVariable ?: return false
            if (variable in visited) return false
            if (variable is PsiParameter && variable.declarationScope is PsiMethod) {
                val method = variable.declarationScope as PsiMethod
                val index = method.parameterList.getParameterIndex(variable)
                ReferencesSearch.search(method).asSequence().take(80).any { reference ->
                    val call = reference.element.parent as? PsiCallExpression
                    variables(call?.argumentList?.expressions?.getOrNull(index),visited + variable)
                }
            } else variables(variable.initializer,visited + variable)
        }
        is PsiMethodCallExpression -> {
            val receiver = expression.methodExpression.qualifierExpression
            expression.methodExpression.referenceName == "getVariables" &&
                (receiver?.type?.canonicalText?.endsWith("ExtendedState") == true ||
                receiver?.text?.contains("getExtendedState()") == true || receiver?.text == "extendedState")
        }
        else -> false
    }
}

fun history(root: PsiMethod): Step {
    val events = mutableListOf<Step>()
    for (method in methods(root)) {
        method.body?.accept(object : JavaRecursiveElementWalkingVisitor() {
            override fun visitMethodCallExpression(expression: PsiMethodCallExpression) {
                super.visitMethodCallExpression(expression)
                val ref = expression.methodExpression
                val op = ref.referenceName ?: return
                if (op !in listOf("put","get","remove","putAll","clear","containsKey") || !variables(ref.qualifierExpression)) return
                val arg = expression.argumentList.expressions.firstOrNull()
                val key = if (op in listOf("clear","putAll")) "*" else
                    arg?.let { JavaPsiFacade.getInstance(root.project).constantEvaluationHelper.computeConstantExpression(it) }
                        ?.toString() ?: "? ${arg?.text} @ ${expression.source()}"
                events.add(Step("${method.name} · $op${expression.argumentList.text}",expression.pointer(),
                    method.identity() + "\n" + expression.source() + "\n" + expression.parent.text,kind = op,key = key))
            }
        })
    }
    val groups = events.groupBy { it.key }.map { (key, uses) ->
        val warnings = buildList {
            if (uses.count { it.kind == "put" } > 1) add("возможна перезапись")
            if (uses.none { it.kind == "get" } && uses.any { it.kind == "put" }) add("чтение не найдено")
            if (uses.none { it.kind == "put" } && uses.any { it.kind == "get" }) add("инициализация не найдена")
            if (uses.any { it.kind == "clear" }) add("очистка контекста")
        }
        Step(key,uses.first().location,warnings.joinToString("\n"),uses,"Key",key)
    }
    return Step("ExtendedState · места использования", root.pointer(),root.identity(),groups,"Static")
}
