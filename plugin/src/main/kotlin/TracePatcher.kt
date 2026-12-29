package flow

import com.intellij.execution.Executor
import com.intellij.execution.configurations.*
import com.intellij.execution.runners.JavaProgramPatcher
import com.intellij.openapi.util.Key
import java.nio.file.*

data class Session(val options: String, val path: Path)
val sessionKey = Key.create<Session>("execution.flow.session")

class TracePatcher : JavaProgramPatcher() {
    override fun patchJavaParameters(executor: Executor, configuration: RunProfile, params: JavaParameters) {
        val project = (configuration as? RunConfiguration)?.project ?: return
        val session = project.getUserData(sessionKey) ?: return
        if (Files.exists(session.path)) return
        val agent = session.path.resolveSibling("execution-agent.jar")
        params.vmParametersList.add("-javaagent:$agent=${session.options}")
    }
}
