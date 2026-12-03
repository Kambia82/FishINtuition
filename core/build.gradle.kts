// Pure-Kotlin fishing logic: models, recommendation engine, water ranking.
// No Android dependencies (Room *annotations* only, via room-common), so it
// can be unit-tested on the JVM and later shared with iOS via Kotlin Multiplatform.
plugins {
  alias(libs.plugins.kotlin.jvm)
}

java {
  sourceCompatibility = JavaVersion.VERSION_11
  targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
  compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
  implementation(libs.androidx.room.common)
  implementation(libs.moshi)
  testImplementation(libs.junit)
}
