package flow

import com.intellij.psi.PsiMethod
import com.intellij.psi.util.PsiModificationTracker
import java.util.Collections

class AnalysisCache {
    private val cache = Collections.synchronizedMap(object : LinkedHashMap<Pair<String,Int>,Step>(8,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String,Int>,Step>) = size > 6
    })
    @Volatile private var version = -1L

    fun clear() = cache.clear()

    fun analyze(method: PsiMethod, mode: Int): Step {
        val current = PsiModificationTracker.getInstance(method.project).modificationCount
        if (version != current) {
            clear()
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
