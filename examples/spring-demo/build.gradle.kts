plugins { application }
application { mainClass.set("demo.Demo") }
dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.3.5"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.statemachine:spring-statemachine-core:4.0.0")
    implementation("org.springframework.kafka:spring-kafka")
    runtimeOnly("com.h2database:h2")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
tasks.withType<JavaCompile>().configureEach { options.compilerArgs.add("-parameters") }
tasks.test {
    dependsOn(":runtime-agent:jar")
    val trace = layout.buildDirectory.file("demo.tsv").get().asFile
    doFirst { trace.delete() }
    jvmArgs("-javaagent:${project(":runtime-agent").layout.buildDirectory.get()}/libs/execution-agent.jar=demo.,$trace,values")
}
