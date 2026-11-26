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
    description = "Adds a Cast button to the Bare Browser fullscreen player top bar using native Remote Playback API.",
    default = false,
) {
    execute {
        val playerClass = PlayerLayoutBarsFingerprint.classDef

        if (!playerClass.interfaces.contains("Landroid/view/View\$OnClickListener;")) {
            playerClass.interfaces.add("Landroid/view/View\$OnClickListener;")
        }

        val onClickMethod = ImmutableMethod(
            playerClass.type,
            "onClick",
            listOf(ImmutableMethodParameter("Landroid/view/View;", null, "view")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        val castJs =
            "const v=bp.v;if(!v)return null;v.disableRemotePlayback=false;" +
                "v.removeAttribute('disableremoteplayback');" +
                "if(v.remote&&v.remote.prompt){v.remote.prompt().catch(()=>{});}return true;"

        onClickMethod.addInstructions(
            0,
            """
                const-string v0, "Cast"
                invoke-virtual { p0, v0 }, Lv81;->o(Ljava/lang/String;)V
                iget-object v0, p0, Lv81;->r:Lc81;
                if-eqz v0, :end_click
                const-string v1, "$castJs"
                invoke-static { v1 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v1
                const/4 v2, 0x1
                invoke-virtual { v0, v1, v2 }, Lc81;->g(Ljava/lang/String;Z)V
                :end_click
                return-void
            """.trimIndent(),
        )

        val addCastButtonMethod = ImmutableMethod(
            playerClass.type,
            "addCastButton",
            listOf(ImmutableMethodParameter("Lv81;", null, "player")),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(6, emptyList(), null, null),
        ).toMutable()

        addCastButtonMethod.addInstructions(
            0,
            """
                iget-object v0, p0, Lv81;->S:Landroid/widget/LinearLayout;
                if-eqz v0, :end_add
                const-string v1, "bare_cast_btn"
                invoke-virtual { v0, v1 }, Landroid/view/View;->findViewWithTag(Ljava/lang/Object;)Landroid/view/View;
                move-result-object v2
                if-nez v2, :end_add
                invoke-virtual { p0 }, Landroid/view/View;->getContext()Landroid/content/Context;
                move-result-object v2
                new-instance v3, Landroid/widget/TextView;
                invoke-direct { v3, v2 }, Landroid/widget/TextView;-><init>(Landroid/content/Context;)V
                invoke-virtual { v3, v1 }, Landroid/view/View;->setTag(Ljava/lang/Object;)V
                const-string v1, "CAST"
                invoke-virtual { v3, v1 }, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
                const/4 v1, -0x1
                invoke-virtual { v3, v1 }, Landroid/widget/TextView;->setTextColor(I)V
                const/4 v1, 0x2
                const/high16 v2, 0x41400000
                invoke-virtual { v3, v1, v2 }, Landroid/widget/TextView;->setTextSize(IF)V
                const/16 v1, 0x11
                invoke-virtual { v3, v1 }, Landroid/widget/TextView;->setGravity(I)V
                const/16 v1, 0xa
                invoke-virtual { p0, v1 }, Lv81;->b(I)I
                move-result v1
                const/4 v2, 0x6
                invoke-virtual { p0, v2 }, Lv81;->b(I)I
                move-result v2
                invoke-virtual { v3, v1, v2, v1, v2 }, Landroid/view/View;->setPadding(IIII)V
                const/4 v1, 0x1
                invoke-virtual { v3, v1 }, Landroid/view/View;->setClickable(Z)V
                invoke-virtual { v3, p0 }, Landroid/view/View;->setOnClickListener(Landroid/view/View${'$'}OnClickListener;)V
                invoke-virtual { v0, v3 }, Landroid/view/ViewGroup;->addView(Landroid/view/View;)V
                :end_add
                return-void
            """.trimIndent(),
        )

        playerClass.methods.add(onClickMethod)
        playerClass.methods.add(addCastButtonMethod)

        val layoutBarsMethod = PlayerLayoutBarsFingerprint.method
        layoutBarsMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p0 }, Lv81;->addCastButton(Lv81;)V
            """.trimIndent(),
        )
    }
}
