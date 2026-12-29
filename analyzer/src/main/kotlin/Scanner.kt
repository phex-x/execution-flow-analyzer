package flow

import com.intellij.psi.*
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.openapi.project.Project
import com.intellij.openapi.progress.ProgressManager

data class Endpoint(val title: String, val method: SmartPsiElementPointer<PsiMethod>, val inputs: List<String>) {
    override fun toString() = title
}

fun route(base: String, path: String) =
    "/" + listOf(base, path).map { it.trim('/') }.filter { it.isNotEmpty() }.joinToString("/")

private fun PsiModifierListOwner.mapping() = modifierList?.annotations?.firstOrNull {
    it.qualifiedName in listOf("Request","Get","Put","Post","Patch","Delete").map { verb ->
        "org.springframework.web.bind.annotation.${verb}Mapping"
    }
}

private fun PsiAnnotation.valuesOf(name: String): List<String> {
    val value = findDeclaredAttributeValue(name) ?: return emptyList()
    val items = (value as? PsiArrayInitializerMemberValue)?.initializers ?: arrayOf(value)
    return items.map {
        JavaPsiFacade.getInstance(project).constantEvaluationHelper.computeConstantExpression(it) as? String ?: it.text
    }
}

private fun PsiAnnotation.paths() = valuesOf("path").ifEmpty { valuesOf("value") }.ifEmpty { listOf("") }

class Scanner(private val project: Project) {
    fun scan(): List<Endpoint> = buildList {
        val manager = PsiManager.getInstance(project)
        val pointers = SmartPointerManager.getInstance(project)
        for (file in FilenameIndex.getAllFilesByExt(project, "java", GlobalSearchScope.projectScope(project))) {
            ProgressManager.checkCanceled()
            val java = manager.findFile(file) as? PsiJavaFile ?: continue
            for (type in java.classes) {
                val hierarchy = generateSequence(type) { it.superClass }.take(64).toList() + type.interfaces
                if (hierarchy.none { it.hasAnnotation("org.springframework.stereotype.Controller") ||
                    it.hasAnnotation("org.springframework.web.bind.annotation.RestController") }) continue
                val root = hierarchy.firstNotNullOfOrNull { it.mapping() }
                val bases = root?.paths() ?: listOf("")
                for (method in type.allMethods) {
                    val mapping = method.mapping() ?: method.findSuperMethods().firstNotNullOfOrNull { it.mapping() } ?: continue
                    val verb = mapping.qualifiedName!!.substringAfterLast('.').removeSuffix("Mapping").uppercase()
                    val local = if (verb == "REQUEST") mapping.valuesOf("method").map { it.substringAfterLast('.') }.ifEmpty { listOf("*") } else listOf(verb)
                    val verbs = if (local == listOf("*")) root?.valuesOf("method")?.map { it.substringAfterLast('.') }?.ifEmpty { local } ?: local else local
                    val inherited = method.findSuperMethods()
                    val inputs = method.parameterList.parameters.mapIndexed { index, parameter ->
                        val annotations = (listOf(parameter) + inherited.mapNotNull { it.parameterList.parameters.getOrNull(index) })
                            .flatMap { it.annotations.toList() }.distinctBy { it.qualifiedName }
                        (annotations.map { it.text } + parameter.type.presentableText + parameter.name).joinToString(" ")
                    }
                    for (base in bases) for (path in mapping.paths()) for (http in verbs) {
                        add(Endpoint("${type.name} · $http ${route(base,path)}", pointers.createSmartPsiElementPointer(method), inputs))
                    }
                }
            }
        }
    }.distinctBy { it.title to it.method }.sortedBy { it.title }
}
