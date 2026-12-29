package flow

import com.intellij.openapi.application.smartReadAction
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.util.Key
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker

data class ServiceOverview(val endpoints: List<Endpoint>, val routes: List<Step>)

private val overviewKey = Key.create<CachedValue<ServiceOverview>>("execution.flow.routes")

fun refreshOverview(project: Project): ServiceOverview {
    project.putUserData(overviewKey, null)
    return serviceOverview(project)
}

fun serviceOverview(project: Project): ServiceOverview =
    CachedValuesManager.getManager(project).getCachedValue(project,overviewKey, {
        val endpoints = Scanner(project).scan()
        val routes = endpoints.mapNotNull { endpoint ->
            ProgressManager.checkCanceled()
            val method = endpoint.method.element ?: return@mapNotNull null
            val controller = Calls(servicesOnly = true).trace(method)
            controller.copy(label = endpoint.title + " · " + method.name,kind = "REST",
                detail = controller.detail + "\n" + endpoint.inputs.joinToString("\n"))
        }
        CachedValueProvider.Result.create(ServiceOverview(endpoints,routes),
            PsiModificationTracker.MODIFICATION_COUNT,ProjectRootManager.getInstance(project))
    },false)

class ScanOnOpen : ProjectActivity {
    override suspend fun execute(project: Project) {
        smartReadAction(project) { serviceOverview(project) }
    }
}
