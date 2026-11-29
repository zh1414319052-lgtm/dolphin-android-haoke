// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.updates;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import org.dolphinemu.dolphinemu.BuildConfig;
import org.dolphinemu.dolphinemu.R;
import org.dolphinemu.dolphinemu.ui.main.MainActivity;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home-library-only update controller for Dolphin Emulator (Haoke Edition).
 * Never runs during EmulationActivity or while modal dialogs/sheets are open.
 */
public final class HaokeUpdateController implements AutoCloseable {
    interface Backend {
        void setAllowed(boolean allowed);
        HaokeUpdateClient.Result check(boolean manual);
        boolean present(Runnable show, boolean manual);
        boolean later();
        boolean ignore();
        String pageUrlFromUserGesture();
        void dispose();
    }

    private static final class LiveBackend implements Backend {
        private final HaokeUpdateClient client;

        LiveBackend(Context context) {
            client = new HaokeUpdateClient(context);
        }

        @Override public void setAllowed(boolean allowed) { client.setAllowed(allowed); }
        @Override public HaokeUpdateClient.Result check(boolean manual) { return client.check(manual); }
        @Override public boolean present(Runnable show, boolean manual) { return client.present(show, manual); }
        @Override public boolean later() { return client.later(); }
        @Override public boolean ignore() { return client.ignore(); }
        @Override public String pageUrlFromUserGesture() { return client.pageUrlFromUserGesture(); }
        @Override public void dispose() { client.dispose(); }
    }

    private static final long SETTLE_MS = 500L;
    private final MainActivity activity;
    private final View root;
    private final Backend client;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "haoke-update-worker");
        t.setDaemon(true);
        return t;
    });
    private final Runnable scheduledCheck = () -> startCheck(false);

    private boolean resumed;
    private boolean disposed;
    private boolean safe;
    private boolean busy;
    private boolean manualRequested;
    private boolean manualInFlight;
    private boolean ownDialog;
    private boolean retryScheduled;
    private boolean checkWhenIdle;
    private int retries;
    private long generation;
    private long flightGeneration;
    private AlertDialog dialog;
    private Snackbar status;

    public HaokeUpdateController(MainActivity activity) {
        this(activity, new LiveBackend(activity.getApplicationContext()));
    }

    HaokeUpdateController(MainActivity activity, Backend backend) {
        this.activity = activity;
        this.root = activity.findViewById(android.R.id.content);
        this.client = backend;
    }

    public void onResume() {
        resumed = true;
        retries = 0;
        updateEligibility();
    }

    public void onPause() {
        resumed = false;
        manualRequested = false;
        becomeUnsafe();
        dismissDialog();
    }

    public void onWindowFocusChanged(boolean hasFocus) {
        if (!hasFocus && !ownDialog) {
            manualRequested = false;
        }
        updateEligibility();
    }

    public void onDirectoriesReady() {
        updateEligibility();
    }

    /** Promotes an in-flight automatic check instead of issuing a duplicate request. */
    public void checkManually() {
        if (disposed || !resumed || ownDialog) return;
        manualRequested = true;
        updateEligibility();
        if (safe) {
            startCheck(true);
        } else {
            // If About/modal sheet is still dismissing, retry once focus settles.
            main.postDelayed(() -> {
                if (manualRequested && !disposed && resumed) {
                    updateEligibility();
                    if (safe) startCheck(true);
                }
            }, 250L);
        }
    }

    private boolean pageIsSafe() {
        if (!resumed || disposed || activity.isFinishing() || activity.isDestroyed()
                || !activity.isHaokeUpdatePageSafe()) {
            return false;
        }
        return activity.hasWindowFocus() || ownDialog;
    }

    private void showStatus(int resource) {
        showStatus(activity.getString(resource), resource == R.string.haoke_update_checking);
    }

    private void showStatus(String text) {
        showStatus(text, false);
    }

    private void showStatus(String text, boolean working) {
        if (!pageIsSafe() || ownDialog) return;
        hideStatus();
        status = Snackbar.make(root, text, working ? Snackbar.LENGTH_INDEFINITE : Snackbar.LENGTH_LONG);
        status.show();
    }

    private void hideStatus() {
        if (status != null) status.dismiss();
        status = null;
    }

    private void updateEligibility() {
        if (disposed) return;
        if (!pageIsSafe()) {
            becomeUnsafe();
            return;
        }
        client.setAllowed(true);
        boolean entering = !safe;
        safe = true;
        if (ownDialog) return;
        if (manualRequested) {
            startCheck(true);
        } else if (entering && busy) {
            checkWhenIdle = true;
        } else if (entering && !retryScheduled) {
            main.removeCallbacks(scheduledCheck);
            main.postDelayed(scheduledCheck, SETTLE_MS);
        }
    }

    private void becomeUnsafe() {
        hideStatus();
        if (safe || retryScheduled) {
            generation++;
            client.setAllowed(false);
        }
        safe = false;
        checkWhenIdle = false;
        main.removeCallbacks(scheduledCheck);
        retryScheduled = false;
        if (manualInFlight) {
            showStatus(R.string.haoke_update_cancelled);
        }
        if (ownDialog && !resumed) {
            dismissDialog();
        }
    }

    private void startCheck(boolean manual) {
        main.removeCallbacks(scheduledCheck);
        retryScheduled = false;
        if (!pageIsSafe() || ownDialog) {
            updateEligibility();
            return;
        }
        if (busy) {
            if (flightGeneration != generation) {
                if (manual) manualRequested = true;
                else checkWhenIdle = true;
                return;
            }
            if (manual) manualInFlight = true;
            manualRequested = false;
            return;
        }
        safe = true;
        checkWhenIdle = false;
        client.setAllowed(true);
        manualRequested = false;
        manualInFlight = manual;
        busy = true;
        final long ticket = generation;
        flightGeneration = ticket;
        if (manual) showStatus(R.string.haoke_update_checking);
        worker.execute(() -> {
            final HaokeUpdateClient.Result result = client.check(manual);
            main.post(() -> finishCheck(ticket, result));
        });
    }

    private void finishCheck(long ticket, HaokeUpdateClient.Result result) {
        boolean wasManual = manualInFlight;
        busy = false;
        manualInFlight = false;
        if (disposed) return;
        if (ticket != generation || !pageIsSafe() || ownDialog) {
            if (manualRequested && pageIsSafe()) {
                startCheck(true);
            } else if (checkWhenIdle && pageIsSafe()) {
                checkWhenIdle = false;
                main.postDelayed(scheduledCheck, SETTLE_MS);
            } else {
                updateEligibility();
            }
            return;
        }
        if ("throttled".equals(result.kind) && wasManual) {
            startCheck(true);
            return;
        }
        if (("available".equals(result.kind) || "suppressed".equals(result.kind)) && result.release != null) {
            if ("available".equals(result.kind) || wasManual) {
                showRelease(result.release, wasManual);
            }
            return;
        }
        if ("error".equals(result.kind) || "silent-error".equals(result.kind)
                || "throttled".equals(result.kind)) {
            if (wasManual) showStatus(R.string.haoke_update_failed);
            scheduleRetry(result.retryAfterMs);
            return;
        }
        if (wasManual) {
            if ("cancelled".equals(result.kind)) {
                showStatus(R.string.haoke_update_cancelled);
            } else {
                showStatus(activity.getString(R.string.haoke_update_current, BuildConfig.VERSION_NAME));
            }
        }
    }

    private void scheduleRetry(long requestedDelayMs) {
        if (retries >= 2 || !pageIsSafe() || ownDialog) return;
        long delay = Math.max(requestedDelayMs, retries == 0 ? 60_000L : 300_000L);
        retries++;
        retryScheduled = true;
        main.postDelayed(scheduledCheck, delay);
    }

    private void showRelease(HaokeUpdateClient.Release release, boolean manual) {
        if (!pageIsSafe() || ownDialog) return;
        hideStatus();
        Configuration config = activity.getResources().getConfiguration();
        Locale primary = Build.VERSION.SDK_INT >= 24 ? config.getLocales().get(0) : config.locale;
        boolean chinese = primary != null && "zh".equalsIgnoreCase(primary.getLanguage());
        String notes = chinese ? release.notesZh : release.notesEn;
        if (notes == null || notes.trim().isEmpty()) {
            notes = chinese ? release.notesEn : release.notesZh;
        }
        if (notes == null || notes.trim().isEmpty()) {
            notes = activity.getString(R.string.haoke_update_empty_notes);
        }
        AlertDialog prepared = new MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getString(R.string.haoke_update_title, release.versionName))
                .setMessage(activity.getString(R.string.haoke_update_notes, notes))
                .setPositiveButton(R.string.haoke_update_view, (ignored, which) -> openVersionPage())
                .setNegativeButton(R.string.haoke_update_later, (ignored, which) -> {
                    if (!client.later()) choiceFailed();
                })
                .setNeutralButton(R.string.haoke_update_ignore, (ignored, which) -> {
                    if (!client.ignore()) choiceFailed();
                })
                .create();
        prepared.setOnDismissListener(ignored -> {
            ownDialog = false;
            dialog = null;
            main.post(this::updateEligibility);
        });
        boolean shown = client.present(() -> {
            if (!pageIsSafe()) throw new IllegalStateException("Home page no longer safe");
            ownDialog = true;
            dialog = prepared;
            prepared.show();
            TextView message = prepared.findViewById(android.R.id.message);
            if (message != null) message.setTextIsSelectable(true);
        }, manual);
        if (!shown && manual) {
            showStatus(R.string.haoke_update_failed);
        }
    }

    private void openVersionPage() {
        String page = client.pageUrlFromUserGesture();
        if (page == null) {
            choiceFailed();
            return;
        }
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(page)));
        } catch (ActivityNotFoundException ex) {
            Toast.makeText(activity, R.string.haoke_update_browser_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void choiceFailed() {
        Toast.makeText(activity, R.string.haoke_update_storage_failed, Toast.LENGTH_LONG).show();
    }

    private void dismissDialog() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        ownDialog = false;
    }

    @Override
    public void close() {
        disposed = true;
        resumed = false;
        generation++;
        main.removeCallbacksAndMessages(null);
        client.dispose();
        worker.shutdownNow();
        hideStatus();
        dismissDialog();
    }
}
