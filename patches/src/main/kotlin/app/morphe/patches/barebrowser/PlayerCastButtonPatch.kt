package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object PlayerLayoutBarsFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "e",
    returnType = "V",
    parameters = emptyList(),
)

@Suppress("unused")
val playerCastButtonPatch = bytecodePatch(
    name = "Cast button in fullscreen player",
    description = "Adds a Cast button to the Bare Browser fullscreen player top bar. Sends direct video URLs via ACTION_VIEW (video/*) to immediately trigger casting, and blob: pages via ACTION_SEND.",
    default = false,
) {
    execute {
        val playerClass = PlayerLayoutBarsFingerprint.classDef

        if (!playerClass.interfaces.contains("Landroid/view/View\$OnClickListener;")) {
            playerClass.interfaces.add("Landroid/view/View\$OnClickListener;")
        }
        if (!playerClass.interfaces.contains("Lorg/chromium/base/Callback;")) {
            playerClass.interfaces.add("Lorg/chromium/base/Callback;")
        }

        val extractUrlJs =
            "const v=bp.v;if(!v)return 'P:'+location.href;" +
                "const u=v.currentSrc||v.src||'';" +
                "return (u&&!u.startsWith('blob:'))?('V:'+u):('P:'+location.href);"

        val onClickMethod = ImmutableMethod(
            playerClass.type,
            "onClick",
            listOf(ImmutableMethodParameter("Landroid/view/View;", null, "view")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        onClickMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lv81;->r:Lc81;
                if-eqz v0, :end_click
                iget-object v1, v0, Lc81;->v:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v1, :end_click
                iget v2, v0, Lc81;->w:I
                const-string v3, "$extractUrlJs"
                invoke-static { v3 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                const/4 v4, 0x0
                move-object v5, p0
                invoke-static { v1, v2, v3, v4, v5 }, Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_click
                return-void
            """.trimIndent(),
        )

        val onResultMethod = ImmutableMethod(
            playerClass.type,
            "onResult",
            listOf(ImmutableMethodParameter("Ljava/lang/Object;", null, "result")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        onResultMethod.addInstructions(
            0,
            """
                instance-of v0, p1, Ljava/lang/String;
                if-eqz v0, :end_cb
                check-cast p1, Ljava/lang/String;
                const-string v0, "\""
                const-string v1, ""
                invoke-virtual { p1, v0, v1 }, Ljava/lang/String;->replace(Ljava/lang/CharSequence;Ljava/lang/CharSequence;)Ljava/lang/String;
                move-result-object v0
                invoke-virtual { v0 }, Ljava/lang/String;->trim()Ljava/lang/String;
                move-result-object v0
                invoke-virtual { v0 }, Ljava/lang/String;->length()I
                move-result v1
                const/4 v2, 0x2
                if-le v1, v2, :end_cb
                iget-object v1, p0, Lv81;->q:Lorg/chromium/chrome/browser/ChromeTabbedActivity;
                if-eqz v1, :end_cb
                invoke-virtual { v1 }, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;
                move-result-object v4
                const-string v2, "V:"
                invoke-virtual { v0, v2 }, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
                move-result v5
                if-nez v5, :valid_prefix
                const-string v2, "P:"
                invoke-virtual { v0, v2 }, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
                move-result v2
                if-eqz v2, :end_cb
                :valid_prefix
                const/4 v2, 0x2
                invoke-virtual { v0, v2 }, Ljava/lang/String;->substring(I)Ljava/lang/String;
                move-result-object v0
                invoke-virtual { v0 }, Ljava/lang/String;->isEmpty()Z
                move-result v2
                if-nez v2, :end_cb
                if-eqz v5, :send_intent
                new-instance v2, Landroid/content/Intent;
                const-string v3, "android.intent.action.VIEW"
                invoke-direct { v2, v3 }, Landroid/content/Intent;-><init>(Ljava/lang/String;)V
                invoke-static { v0 }, Landroid/net/Uri;->parse(Ljava/lang/String;)Landroid/net/Uri;
                move-result-object v3
                const-string v5, "video/*"
                invoke-virtual { v2, v3, v5 }, Landroid/content/Intent;->setDataAndType(Landroid/net/Uri;Ljava/lang/String;)Landroid/content/Intent;
                goto :select_app
                :send_intent
                new-instance v2, Landroid/content/Intent;
                const-string v3, "android.intent.action.SEND"
                invoke-direct { v2, v3 }, Landroid/content/Intent;-><init>(Ljava/lang/String;)V
                const-string v3, "text/plain"
                invoke-virtual { v2, v3 }, Landroid/content/Intent;->setType(Ljava/lang/String;)Landroid/content/Intent;
                const-string v3, "android.intent.extra.TEXT"
                invoke-virtual { v2, v3, v0 }, Landroid/content/Intent;->putExtra(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;
                :select_app
                const/high16 v3, 0x10000000
                invoke-virtual { v2, v3 }, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;
                const-string v3, "com.instantbits.cast.webvideo"
                invoke-virtual { v2, v3 }, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;
                invoke-virtual { v2, v4 }, Landroid/content/Intent;->resolveActivity(Landroid/content/pm/PackageManager;)Landroid/content/ComponentName;
                move-result-object v3
                if-nez v3, :launch
                const-string v3, "com.bubblesoft.android.bubbleupnp"
                invoke-virtual { v2, v3 }, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;
                invoke-virtual { v2, v4 }, Landroid/content/Intent;->resolveActivity(Landroid/content/pm/PackageManager;)Landroid/content/ComponentName;
                move-result-object v3
                if-nez v3, :launch
                const/4 v3, 0x0
                invoke-virtual { v2, v3 }, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;
                const-string v3, "Cast"
                invoke-static { v2, v3 }, Landroid/content/Intent;->createChooser(Landroid/content/Intent;Ljava/lang/CharSequence;)Landroid/content/Intent;
                move-result-object v2
                const/high16 v3, 0x10000000
                invoke-virtual { v2, v3 }, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;
                :launch
                invoke-virtual { v1, v2 }, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
                :end_cb
                return-void
            """.trimIndent(),
        )

        val addCastButtonMethod = Immutable
