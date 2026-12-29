package flow

import com.intellij.psi.PsiMethod
import com.intellij.psi.util.PsiModificationTracker
import java.util.concurrent.ConcurrentHashMap

class AnalysisCache {
    private val cache = ConcurrentHashMap<Pair<String,Int>,Step>()
    @Volatile private var version = -1L

    fun analyze(method: PsiMethod, mode: Int): Step {
        val current = PsiModificationTracker.getInstance(method.project).modificationCount
        if (version != current || cache.size > 24) {
            cache.clear()
            version = current
        }
        val key = method.identity() to mode
        cache[key]?.let { return it }
        val result = when (mode) {
            1 -> dataFlow(analyze(method,0))
            2 -> scopeTransitions(analyze(method,0),stateFlow(method))
            3 -> history(method)
            else -> Calls().trace(method)
        }
        cache[key] = result
        return result
    }
}
