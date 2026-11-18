package com.kgc.island2.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.IslandPayload
import com.kgc.island2.model.TargetAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OriginAiProcessor(private val context: Context? = null) {

    suspend fun processCopiedOrDraggedText(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        IslandStateEngine.recordClipboard(clean)
        val ctx = context ?: return
        publishSmartTargets(ctx, clean)
    }

    companion object {
        suspend fun processCopiedText(context: Context, rawText: String) {
            val clean = rawText.trim()
            if (clean.isEmpty()) return
            IslandStateEngine.recordClipboard(clean)
            publishSmartTargets(context, clean)
        }

        private suspend fun publishSmartTargets(context: Context, clean: String) =
            withContext(Dispatchers.IO) {
                try {
                    val pm = context.packageManager
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, clean)
                    }
                    val resolves = pm.queryIntentActivities(sendIntent, PackageManager.MATCH_DEFAULT_ONLY)
                    val targets = resolves.take(6).mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        val cls = info.activityInfo?.name.orEmpty()
                        val label = info.loadLabel(pm)?.toString() ?: pkg
                        val icon = info.loadIcon(pm) ?: return@mapNotNull null
                        val launch = pm.getLaunchIntentForPackage(pkg)
                        TargetAppInfo(
                            label = label,
                            packageName = pkg,
                            activityName = cls,
                            icon = icon,
                            launchIntent = launch
                        )
                    }

                    if (targets.isNotEmpty()) {
                        withContext(Dispatchers.Main) {
                            IslandStateEngine.submitPayload(
                                IslandPayload.OriginCopyDragAction(
                                    id = "origin_ai",
                                    extractedText = clean,
                                    categoryLabel = "Origin Smart Share",
                                    targetApps = targets
                                )
                            )
                        }
                    }
                } catch (e: Exception) {
                }
            }
    }
}