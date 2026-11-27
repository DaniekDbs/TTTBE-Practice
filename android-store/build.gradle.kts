plugins { id("com.android.library"); kotlin("android") }
android {
    namespace = "ph.tttbe.storage"
    compileSdk = 36
    buildToolsVersion = "36.1.0"
    defaultConfig { minSdk = 28 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies { api(project(":core")) }
