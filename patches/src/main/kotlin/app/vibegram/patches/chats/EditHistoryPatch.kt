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
 * - Lvr1;->I6(Ls07;, ArrayList, ArrayList, ArrayList)V (ChatActivity.fillMessageMenu)
 * - Lvr1;->Ta(I)V (ChatActivity.processSelectedOption)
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

        val fillMenuMatch = fillMessageMenuFingerprint.matchAll(1..1).single()
        val menuReturnIndices = fillMenuMatch.method.implementation!!.instructions
            .mapIndexedNotNull { index, insn ->
                if (insn.opcode == Opcode.RETURN_VOID) index else null
            }
            .sortedDescending()
        check(menuReturnIndices.isNotEmpty()) { "No return-void found in Lvr1;->I6" }
        for (retIdx in menuReturnIndices) {
            fillMenuMatch.method.addInstructions(
                retIdx,
                """
                    move-object/from16 v0, p0
                    move-object/from16 v1, p1
                    move-object/from16 v2, p2
                    move-object/from16 v3, p3
                    move-object/from16 v4, p4
                    invoke-static {v0, v1, v2, v3, v4}, LVibeGramEditHistory;->addMessageMenuOption(Ljava/lang/Object;Ljava/lang/Object;Ljava/util/ArrayList;Ljava/util/ArrayList;Ljava/util/ArrayList;)V
                """
            )
        }

        val processOptionMatch = processSelectedOptionFingerprint.matchAll(1..1).single()
        processOptionMatch.method.addInstructions(
            0,
            """
                move-object/from16 v0, p0
                move/from16 v1, p1
                invoke-static {v0, v1}, LVibeGramEditHistory;->handleSelectedOption(Ljava/lang/Object;I)Z
                move-result v0
                if-eqz v0, :vg_eh_default_option
                return-void
                :vg_eh_default_option
            """
        )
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

private val fillMessageMenuFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "Ls07;",
            name = "k",
            type = "Lorg/telegram/tgnet/TLRPC\$Message;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lvr1;" &&
            method.name == "I6" &&
            method.parameterTypes.size == 4 &&
            method.parameterTypes[0].toString() == "Ls07;" &&
            method.parameterTypes[1].toString() == "Ljava/util/ArrayList;" &&
            method.parameterTypes[2].toString() == "Ljava/util/ArrayList;" &&
            method.parameterTypes[3].toString() == "Ljava/util/ArrayList;" &&
            method.returnType == "V"
    }
)

private val processSelectedOptionFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "Lvr1;",
            name = "v5",
            type = "Ls07;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lvr1;" &&
            method.name == "Ta" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "I" &&
            method.returnType == "V"
    }
)
