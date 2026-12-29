package flow

import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.util.Key
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker

class ServiceOverview(val endpoints: List<Endpoint>) {
    fun loadRoutes(indices: Iterable<Int>): Map<Int,Step> {
        val calls = Calls(servicesOnly = true)
        return buildMap {
            for (index in indices) {
                ProgressManager.checkCanceled()
                val endpoint = endpoints[index]
                val method = endpoint.method.element ?: continue
                val controller = calls.trace(method)
                put(index,controller.copy(label = endpoint.title + " · " + method.name,kind = "REST",
                    detail = controller.detail + "\n" + endpoint.inputs.joinToString("\n")))
            }
        }
    }
}

private val overviewKey = Key.create<CachedValue<ServiceOverview>>("execution.flow.routes")

fun refreshOverview(project: Project): ServiceOverview {
    project.putUserData(overviewKey, null)
    return serviceOverview(project)
}

fun serviceOverview(project: Project): ServiceOverview =
    CachedValuesManager.getManager(project).getCachedValue(project,overviewKey, {
        CachedValueProvider.Result.create(ServiceOverview(Scanner(project).scan()),
            PsiModificationTracker.MODIFICATION_COUNT,ProjectRootManager.getInstance(project))
    },false)
