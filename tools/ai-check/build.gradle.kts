plugins {
    kotlin("jvm") version "2.3.21"
    application
}

kotlin { jvmToolchain(17) }

sourceSets.main {
    kotlin.srcDirs("src")
    // The app's own pure files: the same rules and tidy-up the phone uses.
    kotlin.srcDir("../../app/src/main/java/com/tsuyoku/ai").also {
        kotlin.include("AiCheck.kt", "ReplyRules.kt", "LocalModels.kt")
    }
}

dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-jvm:0.19.1")
}

application { mainClass.set("AiCheckKt") }
