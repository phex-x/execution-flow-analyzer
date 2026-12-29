dependencies {
    implementation("net.bytebuddy:byte-buddy:1.17.8")
}
tasks.jar {
    archiveFileName.set("execution-agent.jar")
    manifest.attributes("Premain-Class" to "efa.Agent", "Multi-Release" to "true")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.get().filter { it.name.startsWith("byte-buddy") }.map { zipTree(it) })
    exclude("META-INF/*.SF","META-INF/*.RSA","META-INF/*.DSA")
}
tasks.test { dependsOn(tasks.jar); systemProperty("agent",tasks.jar.get().archiveFile.get().asFile) }
dependencies { testImplementation("org.springframework.statemachine:spring-statemachine-core:4.0.0") }
tasks.test { systemProperty("probeClasspath",sourceSets["test"].runtimeClasspath.asPath) }
dependencies { testImplementation("org.springframework:spring-context:6.1.14") }
dependencies { testImplementation("io.opentelemetry:opentelemetry-api:1.43.0") }
