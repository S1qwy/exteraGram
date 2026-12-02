package com.exteragram.messenger.updater;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.pm.PackageInfoCompat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.AlertsCreator;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Checks the fork's GitHub Releases and hands verified APKs to Android's installer. */
public final class ReleaseUpdates {
    private static final String REPOSITORY = "S1qwy/exteraGram";
    private static final String API_URL = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    private static final String DOWNLOAD_URL = "https://github.com/" + REPOSITORY + "/releases/download/";
    private static final Pattern TAG = Pattern.compile("v[0-9][A-Za-z0-9._-]{0,80}");
    private static final Pattern APK = Pattern.compile("S1qwyMessenger-" + Pattern.quote(BuildConfig.FLAVOR) + "-([0-9]{1,10})\\.apk");
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final int MAX_METADATA_BYTES = 2 * 1024 * 1024;
    private static boolean checking;
    private static boolean downloading;
    private static long lastPromptedVersion;

    private ReleaseUpdates() {
    }

    public static void check(Activity activity, boolean force, Browser.Progress progress) {
        long now = System.currentTimeMillis();
        if (checking || downloading || !force && (BuildConfig.DEBUG ||
                Math.abs(now - SharedConfig.lastUpdateCheckTime) < TimeUnit.MINUTES.toMillis(30))) {
            return;
        }
        checking = true;
        SharedConfig.lastUpdateCheckTime = now;
        SharedConfig.saveConfig();
        if (progress != null) {
            progress.init();
        }
        new Thread(() -> {
            try {
                PackageInfo installed = installedPackage(activity);
                Release release = fetchRelease(PackageInfoCompat.getLongVersionCode(installed));
                AndroidUtilities.runOnUIThread(() -> {
                    finishCheck(progress);
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    if (release != null && (force || release.versionCode > lastPromptedVersion)) {
                        lastPromptedVersion = release.versionCode;
                        showUpdate(activity, release);
                    } else if (release == null && force) {
                        showMessage(activity, R.string.YourVersionIsLatest);
                    }
                });
            } catch (Exception error) {
                FileLog.e(error);
                AndroidUtilities.runOnUIThread(() -> {
                    finishCheck(progress);
                    if (force && !activity.isFinishing() && !activity.isDestroyed()) {
                        showMessage(activity, R.string.ForkUpdateCheckFailed);
                    }
                });
            }
        }, "Fork release check").start();
    }

    private static void finishCheck(Browser.Progress progress) {
        checking = false;
        if (progress != null) {
            progress.end();
        }
    }

    private static Release fetchRelease(long installedVersion) throws Exception {
        HttpURLConnection connection = open(API_URL);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (connection.getResponseCode() == HttpURLConnection.HTTP_NOT_FOUND) {
                return null;
            }
            requireSuccess(connection);
            JSONObject metadata;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                copy(input, output, MAX_METADATA_BYTES);
                metadata = new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
            String tag = metadata.getString("tag_name");
            if (!TAG.matcher(tag).matches() || metadata.optBoolean("draft") || metadata.optBoolean("prerelease")) {
                return null;
            }
            JSONArray assets = metadata.getJSONArray("assets");
            Release latest = null;
            for (int index = 0; index < assets.length(); index++) {
                JSONObject asset = assets.getJSONObject(index);
                String name = asset.getString("name");
                Matcher match = APK.matcher(name);
                if (!match.matches() || !"uploaded".equals(asset.optString("state"))) {
                    continue;
                }
                long version = Long.parseLong(match.group(1));
                long size = asset.getLong("size");
                if (version <= installedVersion || size <= 0 || size > 1_000_000_000L || latest != null && version <= latest.versionCode) {
                    continue;
                }
                latest = new Release(tag, name, version, size);
            }
            return latest;
        } finally {
            connection.disconnect();
        }
    }

    private static void showUpdate(Activity activity, Release release) {
        new AlertDialog.Builder(activity)
                .setTitle(LocaleController.getString(R.string.UpdateApp))
                .setMessage(LocaleController.formatString(R.string.AppUpdateVersionAndSize,
                        release.tag.substring(1), AndroidUtilities.formatFileSize(release.size)))
                .setPositiveButton(LocaleController.getString(R.string.AppUpdateNow), (dialog, button) -> download(activity, release))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private static void download(Activity activity, Release release) {
        if (downloading) {
            return;
        }
        downloading = true;
        AlertDialog loading = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        loading.setCancelable(false);
        loading.show();
        new Thread(() -> {
            File apk = new File(activity.getCacheDir(), "s1qwy-update.apk");
            try {
                if (!isValidUpdate(activity, apk, release)) {
                    downloadApk(activity, apk, release);
                }
                AndroidUtilities.runOnUIThread(() -> {
                    downloading = false;
                    loading.dismiss();
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        try {
                            if (!AndroidUtilities.openForView(apk, release.name, "application/vnd.android.package-archive", activity, null, false)) {
                                showMessage(activity, R.string.ForkUpdateDownloadFailed);
                            }
                        } catch (RuntimeException error) {
                            FileLog.e(error);
                            showMessage(activity, R.string.ForkUpdateDownloadFailed);
                        }
                    }
                });
            } catch (Exception error) {
                FileLog.e(error);
                AndroidUtilities.runOnUIThread(() -> {
                    downloading = false;
                    loading.dismiss();
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        showMessage(activity, R.string.ForkUpdateDownloadFailed);
                    }
                });
            }
        }, "Fork APK download").start();
    }

    private static void downloadApk(Activity activity, File apk, Release release) throws Exception {
        File temporary = File.createTempFile("s1qwy-update-", ".apk", activity.getCacheDir());
        try {
            HttpURLConnection connection = open(DOWNLOAD_URL + release.tag + "/" + release.name);
            try {
                requireSuccess(connection);
                try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(temporary)) {
                    copy(input, output, release.size);
                }
            } finally {
                connection.disconnect();
            }
            if (!isValidUpdate(activity, temporary, release)) {
                throw new IOException("Downloaded APK does not match the installed app or release");
            }
            if (apk.exists() && !apk.delete() || !temporary.renameTo(apk)) {
                throw new IOException("Could not save the verified APK");
            }
        } finally {
            if (temporary.exists()) {
                temporary.delete();
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean isValidUpdate(Activity activity, File apk, Release release) throws PackageManager.NameNotFoundException {
        if (!apk.isFile() || apk.length() != release.size) {
            return false;
        }
        PackageInfo installed = installedPackage(activity);
        PackageInfo downloaded = activity.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), signatureFlag());
        return downloaded != null && installed.packageName.equals(downloaded.packageName)
                && PackageInfoCompat.getLongVersionCode(downloaded) == release.versionCode
                && release.versionCode > PackageInfoCompat.getLongVersionCode(installed)
                && sameSigners(installed, downloaded);
    }

    @SuppressWarnings("deprecation")
    private static int signatureFlag() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
    }

    @SuppressWarnings("deprecation")
    private static boolean sameSigners(PackageInfo installed, PackageInfo downloaded) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return installed.signingInfo != null && downloaded.signingInfo != null &&
                    Arrays.equals(installed.signingInfo.getApkContentsSigners(), downloaded.signingInfo.getApkContentsSigners());
        }
        return installed.signatures != null && Arrays.equals(installed.signatures, downloaded.signatures);
    }

    private static PackageInfo installedPackage(Activity activity) throws PackageManager.NameNotFoundException {
        return activity.getPackageManager().getPackageInfo(activity.getPackageName(), signatureFlag());
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty("User-Agent", "S1qwyMessenger/" + BuildConfig.VERSION_NAME);
        return connection;
    }

    private static void requireSuccess(HttpURLConnection connection) throws IOException {
        int status = connection.getResponseCode();
        if (status != HttpURLConnection.HTTP_OK) {
            throw new IOException("Release download failed: HTTP " + status);
        }
    }

    private static void copy(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long bytes = 0;
        for (int read; (read = input.read(buffer)) != -1; ) {
            bytes += read;
            if (bytes > limit) {
                throw new IOException("Release response exceeds its expected size");
            }
            output.write(buffer, 0, read);
        }
    }

    private static void showMessage(Activity activity, int message) {
        AlertsCreator.createSimpleAlert(activity, LocaleController.getString(message)).show();
    }

    private static final class Release {
        final String tag;
        final String name;
        final long versionCode;
        final long size;

        Release(String tag, String name, long versionCode, long size) {
            this.tag = tag;
            this.name = name;
            this.versionCode = versionCode;
            this.size = size;
        }
    }
}
