plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

group = "com.abbas.datastudio"
version = "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

application {
    mainClass.set("com.abbas.desktop.DesktopMainKt")
    applicationName = "AbbasiDataStudio"
}

kotlin {
    sourceSets["main"].kotlin {
        srcDir("src/main/kotlin")
        srcDir(file("../app/src/main/java"))
        include(
            "com/abbas/desktop/**/*.kt",
            "com/example/ai/QaModels.kt",
            "android/util/*.kt",
            "com/example/model/Models.kt",
            "com/example/model/PipelineStage.kt",
            "com/example/model/DashboardTemplates.kt",
            "com/example/workers/ValueParsers.kt",
            "com/example/workers/CoreWorkers.kt",
            "com/example/workers/AnalysisWorkers.kt",
            "com/example/workers/ProblemFixer.kt",
            "com/example/workers/AccuracyAudit.kt",
            "com/example/workers/MlEngine.kt",
            "com/example/workers/MlModelSuite.kt",
            "com/example/workers/WorkerPipeline.kt",
            "com/example/workers/DesktopUnifiedClassifier.kt",
            "com/example/data/parsers/CsvParser.kt",
            "com/example/export/StreamingPdfDataWriter.kt"
        )
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
}

tasks.named<ProcessResources>("processResources") {
    from("../app/src/main/res/mipmap-xxxhdpi/ic_launcher.png") {
        rename { "app_icon.png" }
    }
}

tasks.named<Jar>("jar") {
    manifest {
        attributes["Main-Class"] = "com.abbas.desktop.DesktopMainKt"
    }
}

tasks.register<Copy>("collectAppJars") {
    dependsOn(tasks.named("jar"))
    from(configurations.runtimeClasspath)
    from(tasks.named("jar").map { it.outputs.files })
    into(layout.buildDirectory.dir("jpackage-input"))
}
