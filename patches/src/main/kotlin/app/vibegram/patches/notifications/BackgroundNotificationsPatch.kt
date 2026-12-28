package app.vibegram.patches.notifications

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.vibegram.patches.settings.vibeGramSettingsPatch
import org.w3c.dom.Element

/**
 * Keeps Telegram's built-in pushService ("Restart on close") and pushConnection
 * ("Background connection") enabled for patched APKs without Google FCM, and
 * prompts once on startup to grant unrestricted battery & OEM Autostart permissions.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211):
 * - Lorg/telegram/tgnet/ConnectionsManager;->isPushConnectionEnabled()Z
 * - Lorg/telegram/ui/LaunchActivity;->onCreate(Landroid/os/Bundle;)V
 */
@Suppress("unused")
val backgroundNotificationsPatch = patch(
    name = "Background Notifications",
    description = "Keep Telegram background notification service active and prompt for unrestricted battery and Autostart on first launch.",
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

        val pushConnMatch = pushConnectionEnabledFingerprint.matchAll(1..1).single()
        pushConnMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramBackgroundNotifications;->isEnabled()Z
                move-result v0
                if-eqz v0, :vg_bg_conn_default
                const/4 v0, 0x1
                return v0
                :vg_bg_conn_default
            """
        )

        val launchMatch = bgNotifLaunchOnCreateFingerprint.matchAll(1..1).single()
        val setBgIndex = launchMatch.instructionMatches.first().index + 1
        launchMatch.method.addInstructions(
            setBgIndex,
            """
                invoke-static/range {p0 .. p0}, LVibeGramBackgroundNotifications;->maybePromptOnLaunch(Landroid/app/Activity;)V
            """
        )

        document("AndroidManifest.xml").use { doc ->
            val manifest = doc.documentElement
            val permission = "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"
            val existing = doc.getElementsByTagName("uses-permission")
            var present = false
            for (i in 0 until existing.length) {
                val node = existing.item(i) as? Element ?: continue
                if (node.getAttribute("android:name") == permission) {
                    present = true
                    break
                }
            }
            if (!present) {
                val el = doc.createElement("uses-permission")
                el.setAttribute("android:name", permission)
                manifest.appendChild(el)
            }
        }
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

private val pushConnectionEnabledFingerprint = Fingerprint(
    filters = listOf(
        string("pushConnection"),
        string("backgroundConnection")
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/tgnet/ConnectionsManager;" &&
            method.name == "isPushConnectionEnabled" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "Z"
    }
)

private val bgNotifLaunchOnCreateFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/view/Window;",
            name = "setBackgroundDrawable",
            parameters = listOf("Landroid/graphics/drawable/Drawable;"),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/ui/LaunchActivity;" &&
            method.name == "onCreate" &&
            method.parameterTypes.map { it.toString() } == listOf("Landroid/os/Bundle;") &&
            method.returnType == "V"
    }
)
