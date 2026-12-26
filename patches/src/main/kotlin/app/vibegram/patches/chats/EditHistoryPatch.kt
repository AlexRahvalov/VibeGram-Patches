package app.vibegram.patches.chats

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.vibegram.patches.settings.vibeGramSettingsPatch
import com.android.tools.smali.dexlib2.Opcode

/**
 * Records message text snapshots on new/edited updates and chat rendering,
 * marking messages with saved edit history using a native-themed ✎ icon.
 * Default toggle state is OFF (false). Secret Chats (negative message IDs) stay unaffected.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211):
 * - Lx87;->Y3(ArrayList, ArrayList, ArrayList, Z, I)Z (MessagesController.processUpdateArray)
 * - Lf92;->X2(Ls07;)V (ChatMessageCell.measureTime)
 */
@Suppress("unused")
val editHistoryPatch = patch(
    name = "Edit History",
    description = "Optionally save local edit history for messages in non-secret chats and browse previous versions.",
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
        val appCreateMatch = editHistoryAppOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramEditHistory;->init(Landroid/content/Context;)V
            """
        )

        val processUpdatesMatch = editProcessUpdateArrayFingerprint.matchAll(1..1).single()
        processUpdatesMatch.method.addInstructions(
            0,
            """
                move-object/from16 v0, p1
                invoke-static {v0}, LVibeGramEditHistory;->observeUpdates(Ljava/util/ArrayList;)V
            """
        )

        val measureTimeMatch = editMeasureTimeFingerprint.matchAll(1..1).single()
        val returnIndices = measureTimeMatch.method.implementation!!.instructions
            .mapIndexedNotNull { index, insn ->
                if (insn.opcode == Opcode.RETURN_VOID) index else null
            }
            .sortedDescending()
        check(returnIndices.isNotEmpty()) { "No return-void found in Lf92;->X2(Ls07;)V" }
        for (retIdx in returnIndices) {
            measureTimeMatch.method.addInstructions(
                retIdx,
                """
                    move-object/from16 v0, p0
                    move-object/from16 v1, p1
                    invoke-static {v0, v1}, LVibeGramEditHistory;->onMeasureTime(Ljava/lang/Object;Ljava/lang/Object;)V
                """
            )
        }
    }
}

private val editHistoryAppOnCreateFingerprint = Fingerprint(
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

private val editProcessUpdateArrayFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "Lorg/telegram/tgnet/tl/TL_update\$TL_updateEditMessage;",
            name = "message",
            type = "Lorg/telegram/tgnet/TLRPC\$Message;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lx87;" &&
            method.name == "Y3" &&
            method.parameterTypes.size == 5 &&
            method.returnType == "Z"
    }
)

private val editMeasureTimeFingerprint = Fingerprint(
    filters = listOf(
        string("ImportedMessage"),
        fieldAccess(
            opcode = Opcode.IPUT_OBJECT,
            definingClass = "Lf92;",
            name = "T9",
            type = "Ljava/lang/CharSequence;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lf92;" &&
            method.name == "X2" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "Ls07;" &&
            method.returnType == "V"
    }
)
