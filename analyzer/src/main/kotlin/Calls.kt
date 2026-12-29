package flow

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.*
import com.intellij.psi.search.searches.OverridingMethodsSearch
import com.intellij.psi.util.PsiTreeUtil

data class Step(
    val label: String, val location: SmartPsiElementPointer<PsiElement>,
    val detail: String, val children: List<Step> = emptyList(),
    val kind: String = "Method", val key: String = ""
)

fun PsiElement.pointer() = SmartPointerManager.getInstance(project).createSmartPsiElementPointer(this)

fun PsiElement.source(): String {
    val file = containingFile ?: return ""
    val row = file.viewProvider.document?.getLineNumber(textOffset)?.plus(1)
    return "${file.virtualFile?.path ?: file.name}:$row"
}

fun PsiMethod.identity() = "${containingClass?.qualifiedName}.$name" +
    parameterList.parameters.joinToString(",", "(", ")") { it.type.canonicalText }

private fun PsiMethod.role(): String {
    val owner = containingClass ?: return "Method"
    return listOf("Controller","Service","Repository","Kafka","Client","Guard","Action","StateMachine","Mapper")
        .firstOrNull { role -> owner.name.orEmpty().contains(role) ||
            owner.annotations.any { it.qualifiedName.orEmpty().endsWith(role) } ||
            owner.supers.any { it.name.orEmpty().contains(role) } } ?: "Method"
}

class Calls {
    private var remaining = 1200
    fun trace(method: PsiMethod, ancestors: Set<String> = emptySet(), prefix: String = ""): Step {
        ProgressManager.checkCanceled()
        val id = method.identity()
        val stop = when {
            id in ancestors -> " ↻ рекурсия"
            ancestors.size >= 24 || --remaining <= 0 -> " … лимит"
            else -> ""
        }
        val nested = mutableListOf<Step>()
        if (stop.isEmpty()) method.body?.accept(object : JavaRecursiveElementWalkingVisitor() {
            override fun visitCallExpression(call: PsiCallExpression) {
                super.visitCallExpression(call)
                ProgressManager.checkCanceled()
                if (remaining <= 0) return
                val target = call.resolveMethod()
                val owner = target?.containingClass?.qualifiedName.orEmpty()
                val branch = generateSequence(call.parent) { it.parent }.takeWhile { it != method }
                    .mapNotNull { when (it) {
                        is PsiIfStatement -> if (PsiTreeUtil.isAncestor(it.condition,call,false)) null
                            else (if (PsiTreeUtil.isAncestor(it.elseBranch,call,false)) "else " else "if ") + it.condition?.text
                        is PsiLambdaExpression -> "λ"
                        is PsiLoopStatement -> "loop"
                        is PsiConditionalExpression -> it.condition.text
                        else -> null
                    } }.joinToString(" ")
                val context = if (branch.isEmpty()) "" else "[$branch] "
                if (target != null && target.containingFile is PsiJavaFile && target.containingFile !is PsiCompiledElement) {
                    val variants = if (target.hasModifierProperty("static") || target.isConstructor ||
                        target.hasModifierProperty("private")) emptyList() else
                        OverridingMethodsSearch.search(target).findAll().filter { it.body != null }.take(30)
                    for (candidate in listOf(target) + variants) {
                        if (remaining <= 0) break
                        nested.add(trace(candidate, ancestors + id, context + if (candidate == target) "" else "◇ "))
                    }
                } else if (!owner.startsWith("java.") && (!owner.startsWith("org.springframework.") ||
                        listOf("kafka","statemachine","web.client","data.","web.reactive").any { it in owner })) {
                    remaining--
                    nested.add(Step(context + call.text.take(120),call.pointer(),call.source() + "\n" + call.text,
                        kind = target?.role() ?: "External"))
                }
            }
        })
        return Step(prefix + method.containingClass?.name + "." + method.name + stop,
            method.pointer(), id + "\n" + method.source() + "\n" + method.returnType?.presentableText,
            nested, method.role(), id)
    }
}
