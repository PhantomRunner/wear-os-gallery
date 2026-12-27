import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    id("com.android.application") version "8.13.0" apply false
    id("com.android.library") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}

// GitHub Actions adds the third number and raises it with every release. Change this one for a bigger step.
val appVersion = "0.6"
val appPatch = providers.gradleProperty("appPatch").getOrElse("0").toInt()
// Android refuses an update whose code is not higher, so the code follows the name: 1.2.3 becomes 1002003.
val appVersionCode = appVersion.split('.').map(String::toInt).let { parts ->
    require(parts.size == 2 && parts.all { it in 0..999 } && appPatch in 0..999) { "Expected a version like 1.2 and a patch up to 999" }
    parts[0] * 1_000_000 + parts[1] * 1_000 + appPatch
}

// Android accepts an update, and the watch accepts photos, only from an app signed with the same key.
// One permanent key outside the repository therefore signs every build type of both apps.
val signingFile = File(System.getProperty("user.home"), ".android/pixel-watch-gallery/signing.properties")
val signing = Properties().apply { if (signingFile.isFile) signingFile.inputStream().use(::load) }
if (signing.isEmpty) logger.warn("No signing key at $signingFile: using this machine's debug key. Do not publish these builds.")

subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            defaultConfig {
                versionCode = appVersionCode
                versionName = "$appVersion.$appPatch"
            }
            signingConfigs.create("gallery") {
                if (signing.isEmpty) initWith(signingConfigs.getByName("debug")) else {
                    storeFile = signingFile.resolveSibling(signing.getProperty("storeFile"))
                    storePassword = signing.getProperty("password")
                    keyAlias = signing.getProperty("keyAlias")
                    keyPassword = signing.getProperty("password")
                }
            }
        }
    }
}
