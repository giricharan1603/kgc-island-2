package com.kgc.island2.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.IslandPayload
import com.kgc.island2.model.TargetAppInfo

object OriginAiProcessor {

    fun processCopiedText(context: Context, rawText: String) {
        val clean = rawText.trim()
        if (clean.length < 4) return

        IslandStateEngine.addClipboardEntry(clean)

        val isUrl = clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true)
        val isEmail = clean.contains("@") && clean.contains(".") && !clean.contains(" ")

        val primaryIntent = when {
            isUrl -> Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            isEmail -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$clean")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            else -> Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, clean)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val targetApps = resolveTargetApps(context, primaryIntent)
        val category = when {
            isUrl -> "Open Link"
            isEmail -> "Send Email"
            else -> "Origin Smart Share"
        }

        IslandStateEngine.submitPayload(
            IslandPayload.OriginAiSuggestion(
                id = "origin_ai",
                extractedText = clean,
                actionTitle = category,
                categoryLabel = category,
                primaryIntent = primaryIntent,
                targetApps = targetApps
            )
        )
    }

    private fun resolveTargetApps(context: Context, baseIntent: Intent): List<TargetAppInfo> {
        return try {
            val pm = context.packageManager
            pm.queryIntentActivities(baseIntent, 0)
                .take(5)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val cls = info.activityInfo?.name ?: ""
                    val label = info.loadLabel(pm)?.toString() ?: pkg
                    val icon = info.loadIcon(pm)
                    val launch = Intent(baseIntent).apply {
                        setPackage(pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    TargetAppInfo(
                        label = label,
                        packageName = pkg,
                        activityName = cls,
                        icon = icon,
                        launchIntent = launch
                    )
                }
        } catch (e: Exception) {
            emptyList()
        }
    }
}