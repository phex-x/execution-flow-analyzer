rootProject.name = "execution-flow-analyxer"
include("runtime-agent","analyzer", "plugin", "visualization")
include(":spring-demo")
project(":spring-demo").projectDir = file("examples/spring-demo")
