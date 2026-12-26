package app.vibegram.patches.privacy

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.vibegram.patches.settings.vibeGramSettingsPatch

/**
 * Adds a Privacy / Ghost Mode category to VibeGram Settings, selectively blocks
 * outgoing read-receipt, typing, story-view, and online-status MTProto requests
 * inside ConnectionsManager.sendRequestInternal, pushes an immediate offline
 * status on enable, and optionally overrides the local self-profile status label.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211).
 */
@Suppress("unused")
val ghostModePatch = patch(
    name = "Ghost Mode",
    description = "Hide read receipts, typing status, story views, and online status with toggles in VibeGram Settings.",
    default = true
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
        val appCreateMatch = ghostAppOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramGhostMode;->init(Landroid/content/Context;)V
            """
        )

        val sendRequestMatch = sendRequestInternalFingerprint.matchAll(1..1).single()
        // ConnectionsManager.sendRequestInternal has regs=26, ins=11 (v0..v14 locals, p0=v15, p1=v16).
        // Because p1 is v16 (>= 16), invoke-static/range is required.
        sendRequestMatch.method.addInstructions(
            0,
            """
                invoke-static/range {p1 .. p1}, LVibeGramGhostMode;->shouldBlockRequest(Lorg/telegram/tgnet/TLObject;)Z
                move-result v0
                if-eqz v0, :vg_ghost_allow
                return-void
                :vg_ghost_allow
            """
        )

        val formatStatusMatch = formatUserStatusFingerprint.matchAll(1..1).single()
        // Ln76.d0(int, TLRPC$User, boolean[], boolean[]) has regs=17, ins=4 (p1=v14, p2=v15).
        // Use invoke-static/range to remain safe regardless of register shifts.
        formatStatusMatch.method.addInstructions(
            0,
            """
                invoke-static/range {p1 .. p2}, LVibeGramGhostMode;->getLocalSelfStatus(Lorg/telegram/tgnet/TLRPC${'$'}User;[Z)Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :vg_ghost_default_status
                return-object v0
                :vg_ghost_default_status
            """
        )
    }
}

private val ghostAppOnCreateFingerprint = Fingerprint(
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

private val sendRequestInternalFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lorg/telegram/tgnet/ConnectionsManager;",
            name = "native_sendRequest",
            parameters = listOf("I", "J", "I", "I", "I", "Z", "I", "I"),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/tgnet/ConnectionsManager;" &&
            method.name == "sendRequestInternal" &&
            method.parameterTypes.firstOrNull()?.toString() == "Lorg/telegram/tgnet/TLObject;" &&
            method.returnType == "V"
    }
)

private val formatUserStatusFingerprint = Fingerprint(
    filters = listOf(
        string("Online")
    ),
    custom = { method, classDef ->
        classDef.type == "Ln76;" &&
            method.name == "d0" &&
            method.parameterTypes.size == 4 &&
            method.parameterTypes[0].toString() == "I" &&
            method.parameterTypes[1].toString() == "Lorg/telegram/tgnet/TLRPC\$User;" &&
            method.parameterTypes[2].toString() == "[Z" &&
            method.parameterTypes[3].toString() == "[Z" &&
            method.returnType == "Ljava/lang/String;"
    }
)
