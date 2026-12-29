package flow

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.*
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.OverridingMethodsSearch
import com.intellij.psi.util.PsiTreeUtil

data class Step(
    val label: String, val location: SmartPsiElementPointer<PsiElement>,
    val detail: String, val children: List<Step> = emptyList(),
    val kind: String = "Method", val key: String = "",
    val arguments: List<String> = emptyList(), val callOffset: Int = -1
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

internal fun PsiMethod.projectSource(): Boolean {
    val file = containingFile ?: return false
    if (file !is PsiJavaFile || file is PsiCompiledElement) return false
    val virtual = file.virtualFile ?: return false
    val index = ProjectFileIndex.getInstance(project)
    return index.isInSourceContent(virtual) && !index.isInLibrary(virtual)
}

private fun PsiMethod.service(): Boolean {
    val type = containingClass ?: return false
    return type.hasAnnotation("org.springframework.stereotype.Service") ||
        type.name.orEmpty().removeSuffix("Impl").endsWith("Service") ||
        type.interfaces.any { it.name.orEmpty().endsWith("Service") } ||
        type.qualifiedName.orEmpty().substringBeforeLast('.').split('.').any { it == "service" || it == "services" }
}

class Calls(private val servicesOnly: Boolean = false) {
    private var remaining = 0
    private val overrides = mutableMapOf<PsiMethod,List<PsiMethod>>()
    private val serviceTypes = mutableMapOf<PsiClass,Boolean>()
    private val roles = mutableMapOf<PsiClass,String>()

    private fun PsiMethod.isService(): Boolean {
        val owner = containingClass ?: return false
        return serviceTypes.getOrPut(owner) { service() }
    }

    private fun PsiMethod.nodeRole(): String {
        val owner = containingClass ?: return "Method"
        return roles.getOrPut(owner) { role() }
    }

    private fun implementations(target: PsiMethod): List<PsiMethod> = overrides.getOrPut(target) {
        if (target.isConstructor || target.hasModifierProperty("static") ||
            target.hasModifierProperty("private") || target.hasModifierProperty("final") ||
            target.containingClass?.hasModifierProperty("final") == true) emptyList()
        else OverridingMethodsSearch.search(target,GlobalSearchScope.projectScope(target.project),true)
            .asSequence().filter { it.projectSource() && it.body != null }.take(30).toList()
    }

    private val depth = if (servicesOnly) 3 else 24
    fun trace(method: PsiMethod, ancestors: Set<String> = emptySet(), prefix: String = ""): Step {
        ProgressManager.checkCanceled()
        if (ancestors.isEmpty()) remaining = if (servicesOnly) 100 else 1200
        val id = method.identity()
        remaining--
        val stop = when {
            id in ancestors -> " ↻ рекурсия"
            !method.projectSource() -> " · библиотека"
            ancestors.size >= depth || remaining <= 0 -> " … лимит"
            else -> ""
        }
        val nested = mutableListOf<Step>()
        if (stop.isEmpty()) method.body?.accept(object : JavaRecursiveElementWalkingVisitor() {
            private fun visitTarget(site: PsiElement, target: PsiMethod?, context: String) {
                if (remaining <= 0) return
                val owner = target?.containingClass?.qualifiedName.orEmpty()
                if (target == null || !target.projectSource()) {
                    if (owner.startsWith("java.") || owner.startsWith("javax.") ||
                        owner.startsWith("org.springframework.") && listOf("kafka","statemachine","web.client","data.","web.reactive").none { it in owner }) return
                    remaining--
                    val label = target?.let { "${it.containingClass?.name}.${it.name}()" } ?: site.text.take(120)
                    nested.add(Step(context + label,site.pointer(),site.source() + "\n" + site.text.take(500),
                        kind = if (target == null) "Не разрешён" else "Библиотека",key = target?.identity().orEmpty()))
                    return
                }
                val variants = implementations(target)
                for (candidate in listOf(target) + variants) {
                    if (remaining <= 0) break
                    if (servicesOnly && candidate == target && target.body == null && variants.isNotEmpty()) continue
                    val prefix = context + if (candidate == target) "" else "◇ "
                    val child = if (servicesOnly && !candidate.isService()) {
                        if (candidate == target && variants.isNotEmpty()) continue
                        if (candidate.nodeRole() !in listOf("Repository","Kafka","Client","StateMachine")) continue
                        remaining--
                        Step(prefix + candidate.containingClass?.name + "." + candidate.name,candidate.pointer(),
                            candidate.identity() + "\n" + candidate.source(),kind=candidate.nodeRole(),key=candidate.identity())
                    } else trace(candidate, ancestors + id, prefix)
                    nested.add(child.copy(callOffset = site.textOffset,
                        arguments = if (servicesOnly) emptyList() else (site as? PsiCallExpression)?.argumentList?.expressions.orEmpty().map { it.text },
                        detail = child.detail + "\nВызов: " + site.source() + "\n" + site.text.take(500)))
                }
            }

            override fun visitMethodReferenceExpression(expression: PsiMethodReferenceExpression) {
                super.visitMethodReferenceExpression(expression)
                visitTarget(expression,expression.resolve() as? PsiMethod,"λ ")
            }

            override fun visitCallExpression(call: PsiCallExpression) {
                super.visitCallExpression(call)
                ProgressManager.checkCanceled()
                if (remaining <= 0) return
                val target = call.resolveMethod()
                val branch = generateSequence(call.parent) { it.parent }.takeWhile { it != method }
                    .mapNotNull { when (it) {
                        is PsiIfStatement -> if (PsiTreeUtil.isAncestor(it.condition,call,false)) null
                            else (if (PsiTreeUtil.isAncestor(it.elseBranch,call,false)) "else " else "if ") + it.condition?.text
                        is PsiLambdaExpression -> "λ"
                        is PsiLoopStatement -> "loop"
                        is PsiConditionalExpression -> (if (PsiTreeUtil.isAncestor(it.elseExpression,call,false)) "else " else "if ") + it.condition.text
                        is PsiSwitchBlock -> "switch " + it.expression?.text
                        is PsiCatchSection -> "catch " + it.parameter?.text
                        is PsiTryStatement -> if (PsiTreeUtil.isAncestor(it.finallyBlock,call,false)) "finally" else "try"
                        else -> null
                    } }.joinToString(" ")
                val context = if (branch.isEmpty()) "" else "[$branch] "
                visitTarget(call,target,context)
            }
        })
        return Step(prefix + method.containingClass?.name + "." + method.name + stop,
            method.pointer(), id + "\n" + method.source() + "\n" + method.returnType?.presentableText,
            nested, if (servicesOnly && method.isService()) "Service" else method.nodeRole(), id)
    }
}
