package flow

import com.intellij.psi.*
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.PsiSearchHelper
import com.intellij.psi.search.searches.ClassInheritorsSearch
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.openapi.project.Project
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VfsUtilCore

data class Endpoint(val title: String, val method: SmartPsiElementPointer<PsiMethod>, val inputs: List<String>) {
    override fun toString() = title
}

fun route(base: String, path: String) =
    "/" + listOf(base, path).map { it.trim('/') }.filter { it.isNotEmpty() }.joinToString("/")

private const val WEB = "org.springframework.web.bind.annotation"
private val controllers = setOf("$WEB.RestController", "org.springframework.stereotype.Controller")
private val mappings = listOf("Request","Get","Put","Post","Patch","Delete").associate {
    "$WEB.${it}Mapping" to it.uppercase()
}

private fun PsiAnnotation.springName(allowed: Set<String>): String? {
    val reference = nameReferenceElement ?: return null
    val name = reference.referenceName ?: return null
    val expected = allowed.firstOrNull { it.substringAfterLast('.') == name } ?: return null
    if (reference.isQualified) return expected.takeIf { reference.qualifiedName == it }
    val resolved = qualifiedName
    if (resolved == expected) return expected
    if (resolved != null && resolved.contains('.')) return null
    if (reference.resolve() != null) return null
    val file = containingFile as? PsiJavaFile ?: return null
    val imports = file.importList?.importStatements.orEmpty()
    val explicit = imports.firstOrNull { !it.isOnDemand && it.qualifiedName?.substringAfterLast('.') == name }
    if (explicit != null) return expected.takeIf { explicit.qualifiedName == it }
    return expected.takeIf {
        imports.any { statement -> statement.isOnDemand && statement.qualifiedName == expected.substringBeforeLast('.') }
    }
}

private fun PsiModifierListOwner.mapping() = modifierList?.annotations?.firstOrNull {
    it.springName(mappings.keys) != null
}

private fun PsiClass.isController() = modifierList?.annotations.orEmpty().any {
    it.springName(controllers) != null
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
    private fun candidates(): Set<PsiClass> {
        val scope = GlobalSearchScope.projectScope(project)
        val helper = PsiSearchHelper.getInstance(project)
        val files = java.util.concurrent.ConcurrentHashMap.newKeySet<VirtualFile>()
        for (annotation in controllers) {
            helper.processAllFilesWithWord(annotation.substringAfterLast('.'),scope,{ file ->
                if (file is PsiJavaFile) files.add(file.virtualFile)
                true
            },true)
        }
        if (files.isEmpty()) addUnindexedSources(files,scope)
        val manager = PsiManager.getInstance(project)
        val candidates = linkedSetOf<PsiClass>()
        for (file in files) {
            ProgressManager.checkCanceled()
            val java = manager.findFile(file) as? PsiJavaFile ?: continue
            for (type in java.classes) {
                if (!type.isController()) continue
                candidates.add(type)
                if (!type.hasModifierProperty(PsiModifier.FINAL)) {
                    ClassInheritorsSearch.search(type,scope,true).forEach { child ->
                        candidates.add(child)
                        true
                    }
                }
            }
        }
        return candidates
    }

    private fun addUnindexedSources(files: MutableSet<VirtualFile>, scope: GlobalSearchScope) {
        val base = project.basePath ?: return
        val path = "$base/src/main/java"
        val root = LocalFileSystem.getInstance().findFileByPath(path) ?: return
        if (FilenameIndex.getAllFilesByExt(project,"java",scope).any { it.path.startsWith("$path/") }) return
        val index = ProjectFileIndex.getInstance(project)
        VfsUtilCore.iterateChildrenRecursively(root, { !index.isInLibrary(it) && !index.isExcluded(it) }) { file ->
            ProgressManager.checkCanceled()
            if (!file.isDirectory && file.extension == "java") files.add(file)
            true
        }
    }

    fun scan(): List<Endpoint> = buildList {
        val pointers = SmartPointerManager.getInstance(project)
        for (type in candidates()) {
            ProgressManager.checkCanceled()
            val inheritedMethods = type.extendsListTypes.isNotEmpty() || type.implementsListTypes.isNotEmpty()
            val root = type.mapping() ?: if (inheritedMethods) {
                val parents = generateSequence(type.superClass) { it.superClass }.take(64).toList() + type.interfaces
                parents.firstNotNullOfOrNull { it.mapping() }
            } else null
            val bases = root?.paths() ?: listOf("")
            val methods = if (inheritedMethods) type.allMethods else type.methods
            for (method in methods) {
                ProgressManager.checkCanceled()
                val inherited by lazy(LazyThreadSafetyMode.NONE) {
                    if (inheritedMethods) method.findSuperMethods() else PsiMethod.EMPTY_ARRAY
                }
                val mapping = method.mapping() ?: inherited.firstNotNullOfOrNull { it.mapping() } ?: continue
                val verb = mappings[mapping.springName(mappings.keys)] ?: continue
                val local = if (verb == "REQUEST") mapping.valuesOf("method").map { it.substringAfterLast('.') }.ifEmpty { listOf("*") } else listOf(verb)
                val verbs = if (local == listOf("*")) root?.valuesOf("method")?.map { it.substringAfterLast('.') }?.ifEmpty { local } ?: local else local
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
    }.distinctBy { it.title to it.method }.sortedBy { it.title }
}
