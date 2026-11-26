package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object CreateNewTabFingerprint : Fingerprint(
    definingClass = "Lry2;",
    name = "m",
    returnType = "Lorg/chromium/chrome/browser/tab/Tab;",
    parameters = listOf(
        "Lorg/chromium/content_public/browser/LoadUrlParams;",
        "Ljava/lang/String;",
        "I",
        "Lorg/chromium/chrome/browser/tab/Tab;",
        "I",
        "Landroid/content/Intent;",
        "Z",
    ),
)

@Suppress("unused")
val customNewTabPatch = bytecodePatch(
    name = "Custom New Tab URL from Homepage",
    description = "Redirects new tabs to the custom homepage URL configured in Bare Browser settings.",
    default = false,
) {
    execute {
        val tabCreatorClass = CreateNewTabFingerprint.classDef

        val overrideHelper = ImmutableMethod(
            tabCreatorClass.type,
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
                invoke-static {}, Lr67;->d()Lr67;
                move-result-object v0
                if-eqz v0, :end
                invoke-virtual { v0 }, Lr67;->k()Z
                move-result v1
                if-eqz v1, :end
                invoke-virtual { v0 }, Lr67;->f()Lorg/chromium/url/GURL;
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
                invoke-static/range { p1 .. p1 }, Lry2;->overrideNewTabUrl(Lorg/chromium/content_public/browser/LoadUrlParams;)V
            """.trimIndent(),
        )
    }
}
