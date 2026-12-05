// Part 3 check: runs Gemma 4 E2B and Qwen3 0.6B on this computer with LiteRT-LM's JVM library,
// on the 50 mock prompts the unit tests write to app/build/mock_prompts.tsv, through the app's
// own reply rules (ReplyRules.kt). Not part of the app build. See README.md here.
pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "ai-check"
