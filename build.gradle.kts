// Versoes fixadas (sem wrapper jar commitado: o CI usa Gradle 8.9
// via gradle/actions/setup-gradle; ver .github/workflows/build.yml).
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
