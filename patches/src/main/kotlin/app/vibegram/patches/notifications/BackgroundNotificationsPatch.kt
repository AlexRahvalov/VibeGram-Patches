package app.vibegram.patches.notifications

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.vibegram.patches.settings.vibeGramSettingsPatch
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction

/**
 * Restores native Google Firebase Cloud Messaging (FCM) push registration in re-signed
 * Telegram builds by supplying Telegram's official Google Play certificate SHA-1 in the
 * Firebase Installations "X-Android-Cert" request header, without altering Telegram's
 * native notification channels, services, or UI behavior.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211):
 * - Lorg/telegram/messenger/a;->onCreate()V
 * - Lle4;->c(Ljava/net/URL;Ljava/lang/String;)Ljava/net/HttpURLConnection;
 */
@Suppress("unused")
val backgroundNotificationsPatch = patch(
    name = "Background Notifications",
    description = "Restore native Google Firebase push (FCM) registration in re-signed Telegram builds.",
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
        val appCreateMatch = bgNotifAppOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramBackgroundNotifications;->init(Landroid/content/Context;)V
            """
        )

        val certMatch = firebaseCertHeaderFingerprint.matchAll(1..1).single()
        val addPropMatch = certMatch.instructionMatches.last()
        val addPropInsn = addPropMatch.instruction as FiveRegisterInstruction
        val certReg = addPropInsn.registerE
        certMatch.method.addInstructions(
            addPropMatch.index,
            """
                invoke-static {v$certReg}, LVibeGramBackgroundNotifications;->resolveFirebaseCertHash(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v$certReg
            """
        )
    }
}

private val bgNotifAppOnCreateFingerprint = Fingerprint(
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

private val firebaseCertHeaderFingerprint = Fingerprint(
    filters = listOf(
        string("X-Android-Cert"),
        methodCall(
            definingClass = "Ljava/net/URLConnection;",
            name = "addRequestProperty",
            parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;"),
            returnType = "V",
            location = InstructionLocation.MatchAfterImmediately()
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lle4;" &&
            method.name == "c" &&
            method.parameterTypes.map { it.toString() } == listOf("Ljava/net/URL;", "Ljava/lang/String;") &&
            method.returnType == "Ljava/net/HttpURLConnection;"
    }
)
