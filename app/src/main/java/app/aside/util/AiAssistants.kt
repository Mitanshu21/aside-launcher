package app.aside.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.Toast
import app.aside.launcher

/** The AI button on the home screen: a one-tap shortcut to the user's chosen assistant. */
object AiAssistants {
    data class Assistant(val id: String, val name: String, val pkg: String?, val storeNote: String? = null)

    /**
     * Only real AI assistant apps, each with its Google Play package (checked against the
     * live Play Store), so "Install" always lands on the right listing.
     * Copilot no longer has its own Play listing; Microsoft ships it in the Bing app.
     */
    val all = listOf(
        Assistant("gemini", "Gemini", "com.google.android.apps.bard"),
        Assistant("chatgpt", "ChatGPT", "com.openai.chatgpt"),
        Assistant("claude", "Claude", "com.anthropic.claude"),
        Assistant("perplexity", "Perplexity", "ai.perplexity.app.android"),
        Assistant("copilot", "Copilot", "com.microsoft.bing", "Copilot comes in the Microsoft Bing app."),
        Assistant("grok", "Grok", "ai.x.grok"),
        Assistant("meta", "Meta AI", "com.facebook.stella"),
        Assistant("deepseek", "DeepSeek", "com.deepseek.chat"),
        Assistant("claude_duet", "Claude Duet", "com.anthropic.aibo"),
        Assistant("system", "Device assistant", null),
    )

    /** Unknown ids (including the removed "custom" option) fall back to Gemini. */
    fun current(ctx: Context) = all.firstOrNull { it.id == ctx.launcher.prefs.aiAssistant } ?: all[0]

    fun label(ctx: Context): String {
        val a = current(ctx)
        return if (a.id == "system") "Assistant" else a.name
    }

    /**
     * Sends [text] straight into the chosen assistant via its share target, so the question
     * is already filled in. If the app doesn't accept shares, the text is copied and the app opened.
     */
    /** @return true if handed off to an app; false if a dialog/picker was shown instead. */
    fun ask(activity: Activity, text: String): Boolean {
        val a = current(activity)
        val repo = activity.launcher.repo
        val pkg = a.pkg
        if (pkg == null) {
            copyToClipboard(activity, text)
            openSystemAssistant(activity)
            return true
        }
        if (repo.loaded && repo.findByPackage(pkg) == null) {
            offerInstall(activity, a) {}
            return false
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
            .setPackage(pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            activity.startActivity(send)
            true
        } catch (_: ActivityNotFoundException) {
            copyToClipboard(activity, text)
            Toast.makeText(activity, "Copied, paste it into ${label(activity)}", Toast.LENGTH_LONG).show()
            launch(activity, null)
        }
    }

    private fun copyToClipboard(ctx: Context, text: String) {
        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Aside", text))
    }

    fun webSearch(activity: Activity, query: String) {
        try {
            activity.startActivity(
                Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query)
            )
        } catch (_: Exception) {
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query)))
                )
            } catch (_: Exception) {
                Toast.makeText(activity, "No browser found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** @return true if an app was opened; false if a dialog/picker was shown instead. */
    fun launch(activity: Activity, from: View?, onChanged: () -> Unit = {}): Boolean {
        val repo = activity.launcher.repo
        val a = current(activity)
        when (a.id) {
            "system" -> openSystemAssistant(activity)
            else -> {
                val app = repo.findByPackage(a.pkg!!)
                when {
                    app != null -> repo.launch(activity, app, from)
                    !repo.loaded -> return false // app list still loading on a cold start
                    else -> { offerInstall(activity, a, onChanged); return false }
                }
            }
        }
        return true
    }

    fun choose(activity: Activity, onChosen: () -> Unit) {
        val prefs = activity.launcher.prefs
        val repo = activity.launcher.repo
        val checked = all.indexOfFirst { it.id == current(activity).id }
        val names = all.map { a ->
            val missing = a.pkg != null && repo.loaded && repo.findByPackage(a.pkg) == null
            if (missing) "${a.name}  ·  not installed" else a.name
        }
        activity.dialog()
            .setTitle("AI assistant")
            .setSingleChoiceItems(names.toTypedArray(), checked) { d, which ->
                d.dismiss()
                prefs.aiAssistant = all[which].id
                onChosen()
            }
            .show()
    }

    private fun offerInstall(activity: Activity, a: Assistant, onChanged: () -> Unit) {
        activity.dialog()
            .setTitle("${a.name} isn't installed")
            .setMessage(listOfNotNull(a.storeNote, "Install it from the Play Store, or pick a different assistant.").joinToString("\n\n"))
            .setPositiveButton("Install") { _, _ -> openStore(activity, a.pkg!!) }
            .setNeutralButton("Choose another") { _, _ -> choose(activity, onChanged) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openSystemAssistant(activity: Activity) {
        for (action in listOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND)) {
            try {
                activity.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(activity, "No assistant found", Toast.LENGTH_SHORT).show()
    }

    private fun openStore(ctx: Context, pkg: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (_: ActivityNotFoundException) {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
        }
    }
}
