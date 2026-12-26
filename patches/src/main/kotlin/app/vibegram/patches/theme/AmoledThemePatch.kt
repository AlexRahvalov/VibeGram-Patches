package app.vibegram.patches.theme

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.vibegram.patches.settings.vibeGramSettingsPatch
import com.android.tools.smali.dexlib2.Opcode

/**
 * Applies a true-black AMOLED theme across Telegram and VibeGram Settings
 * whenever a dark Telegram theme is active and the AMOLED toggle in
 * VibeGram Settings is enabled.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211).
 */
@Suppress("unused")
val amoledThemePatch = patch(
    name = "AMOLED Theme",
    description = "True-black AMOLED theme across Telegram and VibeGram Settings with a live toggle.",
    default = false
) {
    compatibleWith(
        Compatibility(
            name = "Telegram Android",
            packageName = "org.telegram.messenger",
            targets = listOf(AppTarget(version = "13.4.6"))
        )
    )

    dependsOn(vibeGramSettingsPatch)

    execute {
        val appCreateMatch = appOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramAmoledTheme;->init(Landroid/content/Context;)V
            """
        )

        val providerColorMatch = themeGetColorProviderFingerprint.matchAll(1..1).single()
        // Lhjb.w0(I, Ldjb;)I has regs=3, ins=2 (v0 local, p0=v1, p1=v2).
        providerColorMatch.method.addInstructions(
            0,
            """
                invoke-static {p0, p1}, LVibeGramAmoledTheme;->resolveColor(ILdjb;)I
                move-result v0
                if-eqz v0, :vg_amoled_w0
                return v0
                :vg_amoled_w0
            """
        )

        val coreColorMatch = themeGetColorCoreFingerprint.matchAll(1..1).single()
        // Lhjb.x0([ZIZ)I has regs=4, ins=3 (v0 local, p0=v1, p1=v2, p2=v3).
        coreColorMatch.method.addInstructions(
            0,
            """
                invoke-static {p1}, LVibeGramAmoledTheme;->resolveColorNoProvider(I)I
                move-result v0
                if-eqz v0, :vg_amoled_x0
                return v0
                :vg_amoled_x0
            """
        )

        val sectionCardMatch = sectionCardColorFingerprint.matchAll(1..1).single()
        // Lz39.getSectionColorForDecoration()I has regs=2, ins=1 (v0 local, p0=v1).
        sectionCardMatch.method.addInstructions(
            0,
            """
                iget-object v0, p0, Lz39;->o2:Ldjb;
                invoke-static {v0}, LVibeGramAmoledTheme;->resolveSectionCardColor(Ldjb;)I
                move-result v0
                if-eqz v0, :vg_amoled_section
                return v0
                :vg_amoled_section
            """
        )
    }
}

private val appOnCreateFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/app/Application;",
            name = "onCreate",
            parameters = emptyList(),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/messenger/a;" &&
            method.name == "onCreate" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "V"
    }
)

private val themeGetColorProviderFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lhjb;",
            name = "x0",
            parameters = listOf("[Z", "I", "Z"),
            returnType = "I"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lhjb;" &&
            method.name == "w0" &&
            method.parameterTypes.map { it.toString() } == listOf("I", "Ldjb;") &&
            method.returnType == "I"
    }
)

private val themeGetColorCoreFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.SGET_OBJECT,
            definingClass = "Lhjb;",
            name = "km",
            type = "Landroid/util/SparseIntArray;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lhjb;" &&
            method.name == "x0" &&
            method.parameterTypes.map { it.toString() } == listOf("[Z", "I", "Z") &&
            method.returnType == "I"
    }
)

private val sectionCardColorFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "Lz39;",
            name = "o2",
            type = "Ldjb;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lz39;" &&
            method.name == "getSectionColorForDecoration" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "I"
    }
)
