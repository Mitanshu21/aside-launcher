package app.aside.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.Toast
import app.aside.data.Prefs
import app.aside.launcher
import app.aside.ui.AppDrawerActivity

/** The AI button on the home screen: a one-tap shortcut to the user's chosen assistant. */
object AiAssistants {
    data class Assistant(val id: String, val name: String, val pkg: String?)

    val all = listOf(
        Assistant("gemini", "Gemini", "com.google.android.apps.bard"),
        Assistant("chatgpt", "ChatGPT", "com.openai.chatgpt"),
        Assistant("claude", "Claude", "com.anthropic.claude"),
        Assistant("perplexity", "Perplexity", "ai.perplexity.app.android"),
        Assistant("copilot", "Copilot", "com.microsoft.copilot"),
        Assistant("system", "Device assistant", null),
        Assistant("custom", "Other app…", null),
    )

    fun current(ctx: Context) = all.firstOrNull { it.id == ctx.launcher.prefs.aiAssistant } ?: all[0]

    fun label(ctx: Context): String {
        val a = current(ctx)
        return when (a.id) {
            "custom" -> ctx.launcher.prefs.getApp(Prefs.KEY_AI_CUSTOM)
                ?.let { ctx.launcher.repo.find(it)?.label } ?: "AI"
            "system" -> "Assistant"
            else -> a.name
        }
    }

    fun launch(activity: Activity, from: View?, onChanged: () -> Unit = {}) {
        val repo = activity.launcher.repo
        val a = current(activity)
        when (a.id) {
            "system" -> openSystemAssistant(activity)
            "custom" -> {
                val app = activity.launcher.prefs.getApp(Prefs.KEY_AI_CUSTOM)?.let(repo::find)
                if (app != null) repo.launch(activity, app, from) else pickCustom(activity)
            }
            else -> {
                val app = repo.findByPackage(a.pkg!!)
                when {
                    app != null -> repo.launch(activity, app, from)
                    !repo.loaded -> Unit // app list still loading on a cold start
                    else -> offerInstall(activity, a, onChanged)
                }
            }
        }
    }

    fun choose(activity: Activity, onChosen: () -> Unit) {
        val prefs = activity.launcher.prefs
        val checked = all.indexOfFirst { it.id == prefs.aiAssistant }
        activity.dialog()
            .setTitle("AI assistant")
            .setSingleChoiceItems(all.map { it.name }.toTypedArray(), checked) { d, which ->
                d.dismiss()
                val a = all[which]
                if (a.id == "custom") {
                    pickCustom(activity)
                } else {
                    prefs.aiAssistant = a.id
                    onChosen()
                }
            }
            .show()
    }

    private fun pickCustom(activity: Activity) {
        activity.startActivity(
            Intent(activity, AppDrawerActivity::class.java).putExtra(AppDrawerActivity.EXTRA_PICK, Prefs.KEY_AI_CUSTOM)
        )
    }

    private fun offerInstall(activity: Activity, a: Assistant, onChanged: () -> Unit) {
        activity.dialog()
            .setTitle("${a.name} isn't installed")
            .setMessage("Install it from the Play Store, or pick a different assistant.")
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
