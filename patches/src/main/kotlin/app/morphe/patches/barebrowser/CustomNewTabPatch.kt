package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.ClassDef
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

internal object HomepageManagerBothKeysFingerprint : Fingerprint(
    strings = listOf("Chrome.Homepage.UseDefaultUri", "Chrome.Homepage.CustomUri"),
)

internal object HomepageManagerCustomUriFingerprint : Fingerprint(
    strings = listOf("Chrome.Homepage.CustomUri"),
)

internal object HomepageManagerUseDefaultFingerprint : Fingerprint(
    strings = listOf("Chrome.Homepage.UseDefaultUri"),
)

internal object HomepageManagerDirectFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/homepage/HomepageManager;",
)

internal object LoadUrlParamsResolveFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/content_public/browser/LoadUrlParams;",
    strings = listOf("url"),
)

internal object GurlResolveFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/url/GURL;",
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
)

private fun findHomepageManagerByContract(classes: Iterable<ClassDef>): ClassDef? {
    return classes.firstOrNull { classDef ->
        val type = classDef.type
        if (type.startsWith("Ljava/") ||
            type.startsWith("Landroid/") ||
            type.startsWith("Landroidx/") ||
            type.startsWith("Lorg/chromium/")
        ) {
            return@firstOrNull false
        }

        val hasSingleton = classDef.methods.any { method ->
            (method.accessFlags and AccessFlags.STATIC.value) != 0 &&
                method.parameterTypes.isEmpty() &&
                method.returnType == type
        }
        val hasEnabledCheck = classDef.methods.any { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.parameterTypes.isEmpty() &&
                method.returnType == "Z"
        }
        val hasGurlGetter = classDef.methods.any { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.parameterTypes.isEmpty() &&
                method.returnType == "Lorg/chromium/url/GURL;"
        }

        hasSingleton && hasEnabledCheck && hasGurlGetter
    }
}

@Suppress("unused")
val customNewTabPatch = bytecodePatch(
    name = "Custom New Tab URL from Homepage",
    description = "Redirects new tabs to the custom homepage URL configured in Bare Browser settings.",
    default = false,
) {
    execute {
        val homepageClass = listOf(
            HomepageManagerBothKeysFingerprint,
            HomepageManagerCustomUriFingerprint,
            HomepageManagerUseDefaultFingerprint,
            HomepageManagerDirectFingerprint,
        ).firstNotNullOfOrNull { fp -> runCatching { fp.classDef }.getOrNull() }
            ?: findHomepageManagerByContract(classes.map { it.classDef })
            ?: return@execute

        val homepageType = homepageClass.type

        val getInstanceMethod = homepageClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) != 0 &&
                method.parameterTypes.isEmpty() &&
                method.returnType == homepageType
        } ?: return@execute

        val isEnabledMethod = homepageClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.parameterTypes.isEmpty() &&
                method.returnType == "Z"
        } ?: return@execute

        val getHomepageGurlMethod = homepageClass.methods.firstOrNull { method ->
            (method.accessFlags and AccessFlags.STATIC.value) == 0 &&
                method.parameterTypes.isEmpty() &&
                method.returnType == "Lorg/chromium/url/GURL;"
        } ?: return@execute

        val tabCreatorClass = CreateNewTabFingerprint.classDef
        val tabCreatorType = tabCreatorClass.type

        val loadUrlParamsClass = runCatching { LoadUrlParamsResolveFingerprint.classDef }.getOrNull()
        val urlFieldName = loadUrlParamsClass?.fields
            ?.firstOrNull { it.type == "Ljava/lang/String;" && (it.accessFlags and AccessFlags.STATIC.value) == 0 }
            ?.name
            ?: "a"

        val gurlClass = runCatching { GurlResolveFingerprint.classDef }.getOrNull()
        val gurlSpecFieldName = gurlClass?.fields
            ?.firstOrNull { it.type == "Ljava/lang/String;" && (it.accessFlags and AccessFlags.STATIC.value) == 0 }
            ?.name
            ?: "a"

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
                iget-object v0, p0, Lorg/chromium/content_public/browser/LoadUrlParams;->$urlFieldName:Ljava/lang/String;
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
                invoke-static {}, $homepageType->${getInstanceMethod.name}()$homepageType
                move-result-object v0
                if-eqz v0, :end
                invoke-virtual { v0 }, $homepageType->${isEnabledMethod.name}()Z
                move-result v1
                if-eqz v1, :end
                invoke-virtual { v0 }, $homepageType->${getHomepageGurlMethod.name}()Lorg/chromium/url/GURL;
                move-result-object v0
                if-eqz v0, :end
                iget-object v0, v0, Lorg/chromium/url/GURL;->$gurlSpecFieldName:Ljava/lang/String;
                if-eqz v0, :end
                invoke-virtual { v0 }, Ljava/lang/String;->isEmpty()Z
                move-result v1
                if-nez v1, :end
                iput-object v0, p0, Lorg/chromium/content_public/browser/LoadUrlParams;->$urlFieldName:Ljava/lang/String;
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
