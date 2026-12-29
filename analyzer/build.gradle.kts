val idea = file(providers.gradleProperty("ideaHome").getOrElse("/Applications/IntelliJ IDEA.app/Contents"))
dependencies {
    compileOnly(files(fileTree(idea.resolve("lib")) { include("*.jar") },
        fileTree(idea.resolve("plugins/java/lib")) { include("*.jar") }))
}
