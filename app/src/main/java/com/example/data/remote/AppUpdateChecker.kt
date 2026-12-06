package com.example.data.remote

import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String? = null,
    val name: String? = null,
    val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto>? = null
)

@JsonClass(generateAdapter = true)
data class GitHubAssetDto(
    val name: String? = null,
    @Json(name = "browser_download_url") val browserDownloadUrl: String? = null
)

data class AppUpdateInfo(
    val latestTag: String,
    val currentVersion: String,
    val isUpdateAvailable: Boolean,
    val releaseNotes: String,
    val downloadUrl: String
)

object AppUpdateChecker {
    private val repoRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val moshi = Moshi.Builder().build()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isValidRepoSlug(repo: String): Boolean = repoRegex.matches(repo.trim())

    suspend fun checkLatestGitHubRelease(repoSlug: String): Result<AppUpdateInfo> =
        withContext(Dispatchers.IO) {
            val cleanRepo = repoSlug.trim()
            if (!isValidRepoSlug(cleanRepo)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Enter GitHub repo as owner/repository (e.g. myorg/pole-report).")
                )
            }
            try {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/$cleanRepo/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "PoleReport-Android")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.code == 404) {
                        return@withContext Result.failure(
                            IllegalStateException("No published GitHub Releases found yet for $cleanRepo.")
                        )
                    }
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("GitHub check failed (HTTP ${response.code}).")
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    val dto = moshi.adapter(GitHubReleaseDto::class.java).fromJson(body)
                        ?: return@withContext Result.failure(IllegalStateException("Invalid GitHub release payload."))

                    val tag = dto.tagName.orEmpty().trim()
                    val cleanLatest = tag.removePrefix("v").removePrefix("V")
                    val current = BuildConfig.VERSION_NAME
                    val apkAsset = dto.assets.orEmpty().firstOrNull {
                        it.name?.endsWith(".apk", ignoreCase = true) == true &&
                            it.browserDownloadUrl?.startsWith("https://github.com/") == true
                    }
                    val downloadUrl = apkAsset?.browserDownloadUrl
                        ?: dto.htmlUrl?.takeIf { it.startsWith("https://github.com/") }
                        ?: "https://github.com/$cleanRepo/releases/latest"

                    Result.success(
                        AppUpdateInfo(
                            latestTag = tag.ifBlank { cleanLatest },
                            currentVersion = current,
                            isUpdateAvailable = isNewerVersion(cleanLatest, current),
                            releaseNotes = dto.body.orEmpty().ifBlank { "New build available on GitHub Releases." },
                            downloadUrl = downloadUrl
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = latest.split(".").map { it.toIntOrNull() ?: 0 }
        val currentParts = current.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }
}
