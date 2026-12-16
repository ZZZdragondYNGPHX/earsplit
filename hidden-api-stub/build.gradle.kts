import java.util.Properties
plugins { `java-library` }

val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val sdk = local.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME")
dependencies { compileOnly(files("$sdk/platforms/android-36/android.jar")) }
