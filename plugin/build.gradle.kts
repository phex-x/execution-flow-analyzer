import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins { id("org.jetbrains.intellij.platform") version "2.10.5" }
repositories { intellijPlatform { defaultRepositories() } }
dependencies {
    implementation(project(":visualization"))
    implementation(project(":analyzer"))
    intellijPlatform {
        local(providers.gradleProperty("ideaHome").getOrElse("/Applications/IntelliJ IDEA.app/Contents"))
        bundledPlugin("com.intellij.java")
        testFramework(TestFrameworkType.Platform)
        testFramework(TestFrameworkType.Plugin.Java)
    }
    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine:5.11.4")
}
intellijPlatform {
    buildSearchableOptions = false
    pluginConfiguration { version = "1.0.1" }
}
tasks.processResources {
    from(project(":runtime-agent").tasks.named("jar")) { into("agent") }
}
tasks.test {
    val demo = rootProject.file("examples/spring-demo/src/main/java/demo")
    inputs.dir(demo)
    systemProperty("demoSources",demo)
}
tasks.buildPlugin { archiveFileName.set("ExecutionFlow.zip") }

val testLibrary = tasks.register<JavaCompile>("compileTestLibrary") {
    source("src/testLibrary/java")
    classpath = files()
    options.release.set(17)
    destinationDirectory.set(layout.buildDirectory.dir("testLibrary/classes"))
}
tasks.test {
    dependsOn(testLibrary)
    inputs.files(testLibrary)
    systemProperty("testLibrary", projectDir.absolutePath)
}
