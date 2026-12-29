package flow

import com.intellij.psi.*

fun dataFlow(step: Step): Step {
    val method = step.location.element as? PsiMethod ?: return step
    val entries = mutableListOf<Step>()
    fun record(element: PsiElement, expression: String) {
        entries.add(Step(expression, element.pointer(), method.identity() + "\n" + element.source() +
            "\n" + element.text, kind = "Data", key = step.key))
    }
    method.parameterList.parameters.forEach { record(it,it.text) }
    method.body?.accept(object : JavaRecursiveElementWalkingVisitor() {
        override fun visitElement(element: PsiElement) {
            when (element) {
                is PsiLocalVariable -> record(element,element.text)
                is PsiAssignmentExpression -> record(element,element.text)
                is PsiReturnStatement -> record(element,element.text)
                is PsiCallExpression -> {
                    val destination = element.resolveMethod()
                    val parameters = destination?.parameterList?.parameters
                    element.argumentList?.expressions?.forEachIndexed { index, argument ->
                        val name = parameters?.getOrNull(index)?.name ?: "#$index"
                        record(argument,"${argument.text} → ${destination?.name ?: element.text.substringBefore('(')}($name)")
                    }
                }
            }
            super.visitElement(element)
        }
    })
    return step.copy(children = entries + step.children.map(::dataFlow))
}
