package flow

import com.intellij.psi.*
import com.intellij.openapi.progress.ProgressManager

fun dataFlow(step: Step): Step = followValues(step,emptyMap())

private fun followValues(step: Step, inherited: Map<String,String>): Step {
    ProgressManager.checkCanceled()
    val method = step.location.element as? PsiMethod ?: return step
    val entries = mutableListOf<Step>()
    val origins = mutableMapOf<String,String>()
    val atCall = mutableMapOf<Int,Map<String,String>>()
    val nested = mutableListOf<Step>()
    fun record(element: PsiElement, expression: String) {
        entries.add(Step(expression,element.pointer(),method.identity() + "\n" + element.source() +
            "\n" + element.text,kind = "Data",key = step.key))
    }
    fun path(name: String): String = origins[name]?.let { "$it → $name" } ?: name
    method.parameterList.parameters.forEachIndexed { index, parameter ->
        val source = step.arguments.getOrNull(index)
        if (source != null) {
            origins[parameter.name] = inherited[source]?.let { "$it → $source" } ?: source
            record(parameter,path(parameter.name))
        } else record(parameter,parameter.text)
    }
    method.body?.accept(object : JavaRecursiveElementWalkingVisitor() {
        override fun visitElement(element: PsiElement) {
            super.visitElement(element)
            when (element) {
                is PsiLocalVariable -> {
                    element.initializer?.let { origins[element.name] = path(it.text).take(500) }
                    record(element,element.text)
                }
                is PsiAssignmentExpression -> {
                    element.rExpression?.let { origins[element.lExpression.text] = path(it.text).take(500) }
                    record(element,element.text)
                }
                is PsiReturnStatement -> record(element,"return " + path(element.returnValue?.text.orEmpty()))
                is PsiCallExpression -> {
                    val names = element.argumentList?.expressions.orEmpty().map { it.text }
                    atCall[element.textOffset] = names.mapNotNull { name -> origins[name]?.let { name to it } }.toMap()
                    val destination = element.resolveMethod()
                    val parameters = destination?.parameterList?.parameters
                    element.argumentList?.expressions?.forEachIndexed { index, argument ->
                        val name = parameters?.getOrNull(index)?.name ?: "#$index"
                        val target = destination?.name ?: element.text.substringBefore('(')
                        record(argument,"${path(argument.text)} → $target($name)")
                    }
                    val ref = (element as? PsiMethodCallExpression)?.methodExpression
                    val setter = ref?.referenceName
                    if (setter != null && setter.startsWith("set") && setter.length > 3) {
                        val arg = element.argumentList?.expressions?.singleOrNull() ?: return
                        record(element,"${path(arg.text)} → ${ref.qualifierExpression?.text ?: "this"}.${setter.drop(3).replaceFirstChar { it.lowercase() }}")
                    }
                }
            }
        }
    })
    for (child in step.children) nested.add(followValues(child,atCall[child.callOffset].orEmpty()))
    return step.copy(children = entries + nested)
}
