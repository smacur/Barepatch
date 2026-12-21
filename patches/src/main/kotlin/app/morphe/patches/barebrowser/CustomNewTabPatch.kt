package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private val createNewTabParams = listOf(
    "Lorg/chromium/content_public/browser/LoadUrlParams;",
    "Ljava/lang/String;",
    "I",
    "Lorg/chromium/chrome/browser/tab/Tab;",
    "I",
    "Landroid/content/Intent;",
    "Z",
)

internal object CreateNewTabFingerprint : Fingerprint(
    returnType = "Lorg/chromium/chrome/browser/tab/Tab;",
    parameters = createNewTabParams,
)

internal object HomepageManagerResolveFingerprint : Fingerprint(
    strings = listOf("Chrome.Homepage.UseDefaultUri", "Chrome.Homepage.CustomUri"),
)

@Suppress("unused")
val customNewTabPatch = bytecodePatch(
    name = "Custom New Tab URL from Homepage",
    description = "Redirects new tabs to the custom homepage URL configured in Bare Browser settings.",
    default = false,
) {
    execute {
        val tabCreatorClass = CreateNewTabFingerprint.classDef
        val tabCreatorType = tabCreatorClass.type

        // Jeśli w Twoim APK R8 zmieniło nazwę singletona strony głównej, od razu zorientujesz się z logu
        // zamiast cicho psuć otwieranie kart.
        val homepageClass = runCatching { HomepageManagerResolveFingerprint.classDef }.getOrNull()
        val homepageType = homepageClass?.type ?: "Lr67;"

        val overrideHelper = ImmutableMethod(
            tabCreatorType,
            "overrideNewTabUrl",
            listOf(
                ImmutableMethodParameter(
                    "Lorg/chromium/content_public/browser/LoadUrlParams;",
                    null,
                    "params",
                ),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(4, emptyList(), null, null),
        ).toMutable()

        overrideHelper.addInstructions(
            0,
            """
                if-eqz p0, :end
                iget-object v0, p0, Lorg/chromium/content_public/browser/LoadUrlParams;->a:Ljava/lang/String;
                if-eqz v0, :end
                const-string v1, "chrome-native://newtab"
                invoke-virtual { v0, v1 }, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
                move-result v1
                if-nez v1, :do_override
                const-string v1, "chrome://newtab"
                invoke-virtual { v0, v1 }, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
                move-result v1
                if-eqz v1, :end
                :do_override
                invoke-static {}, $homepageType->d()$homepageType
                move-result-object v0
                if-eqz v0, :end
                invoke-virtual { v0 }, $homepageType->k()Z
                move-result v1
                if-eqz v1, :end
                invoke-virtual { v0 }, $homepageType->f()Lorg/chromium/url/GURL;
                move-result-object v0
                if-eqz v0, :end
                iget-object v0, v0, Lorg/chromium/url/GURL;->a:Ljava/lang/String;
                if-eqz v0, :end
                invoke-virtual { v0 }, Ljava/lang/String;->isEmpty()Z
                move-result v1
                if-nez v1, :end
                iput-object v0, p0, Lorg/chromium/content_public/browser/LoadUrlParams;->a:Ljava/lang/String;
                :end
                return-void
            """.trimIndent(),
        )

        tabCreatorClass.methods.add(overrideHelper)

        val createTabMethod = CreateNewTabFingerprint.method
        createTabMethod.addInstructions(
            0,
            """
                invoke-static/range { p1 .. p1 }, $tabCreatorType->overrideNewTabUrl(Lorg/chromium/content_public/browser/LoadUrlParams;)V
            """.trimIndent(),
        )
    }
}
