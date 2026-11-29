package org.example.util;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Shared background execution for JavaFX screens.
 *
 * <p>{@link #submitLatest(String, Callable, Consumer, Consumer)} is intentionally
 * latest-result-wins and is only for cancellable/read-style work such as search,
 * refresh and lookup loading. {@link #submitAction(String, Callable, Consumer, Consumer)}
 * is for side-effecting work and is never silently discarded or superseded.
 * {@link #submitSerial(String, Callable, Consumer, Consumer)} provides the same
 * reliable action semantics on a single worker for financial workflows that must
 * not overlap inside one desktop client.</p>
 *
 * <p>The request token used by latest-result-wins tasks intentionally remains valid
 * until the JavaFX callback has executed. Earlier versions removed the token when
 * the background callable finished, which caused the queued {@code Platform.runLater}
 * callback to see a stale request and silently discard valid data.</p>
 */
public final class UiTaskExecutor {
    private static final AtomicInteger THREAD_ID = new AtomicInteger();
    private static final AtomicLong TASK_ID = new AtomicLong();
    private static final int READ_THREADS = Math.max(8,
            Runtime.getRuntime().availableProcessors() * 2);
    private static final int ACTION_THREADS = Math.max(8,
            Runtime.getRuntime().availableProcessors() * 2);

    private static ThreadFactory threadFactory(String prefix) {
        return Thread.ofVirtual().name(prefix + "-", 1).factory();
    }

    /**
     * Read/search executor. Same-key work is superseded explicitly by submitLatest;
     * cross-screen queue saturation is reported instead of silently dropping work.
     */
    private static final ThreadPoolExecutor READ_EXECUTOR = new ThreadPoolExecutor(
            READ_THREADS,
            READ_THREADS,
            30,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(64),
            threadFactory("dse-read"),
            new ThreadPoolExecutor.AbortPolicy());

    /**
     * Side-effecting actions must either run or report rejection. AbortPolicy is
     * deliberate: no save/import/delete request may disappear silently under load.
     */
    private static final ThreadPoolExecutor ACTION_EXECUTOR = new ThreadPoolExecutor(
            ACTION_THREADS,
            ACTION_THREADS,
            30,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128),
            threadFactory("dse-action"),
            new ThreadPoolExecutor.AbortPolicy());

    /** Financial/ordered actions are serialized per desktop client. */
    private static final ThreadPoolExecutor SERIAL_EXECUTOR = new ThreadPoolExecutor(
            1,
            1,
            30,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128),
            threadFactory("dse-serial"),
            new ThreadPoolExecutor.AbortPolicy());

    private static final Map<String, Future<?>> ACTIVE_READS = new ConcurrentHashMap<>();
    private static final Map<String, Long> READ_TOKENS = new ConcurrentHashMap<>();
    private static final Map<String, Future<?>> ACTIVE_ACTIONS = new ConcurrentHashMap<>();
    private static final Map<String, String> ACTIVE_TITLES = new ConcurrentHashMap<>();
    private static final Map<String, Runnable> READ_CLEANUPS = new ConcurrentHashMap<>();
    private static final ReadOnlyIntegerWrapper ACTIVE_TASK_COUNT = new ReadOnlyIntegerWrapper(0);
    private static final ReadOnlyBooleanWrapper BUSY = new ReadOnlyBooleanWrapper(false);
    private static final javafx.beans.property.ReadOnlyStringWrapper ACTIVE_DESCRIPTION =
            new javafx.beans.property.ReadOnlyStringWrapper("Working…");

    public static ReadOnlyIntegerProperty activeTaskCountProperty() {
        return ACTIVE_TASK_COUNT.getReadOnlyProperty();
    }

    public static ReadOnlyBooleanProperty busyProperty() {
        return BUSY.getReadOnlyProperty();
    }

    public static javafx.beans.property.ReadOnlyStringProperty activeDescriptionProperty() {
        return ACTIVE_DESCRIPTION.getReadOnlyProperty();
    }

    public static String getActiveDescription() {
        return ACTIVE_DESCRIPTION.get();
    }

    public static boolean isBusy() {
        return BUSY.get();
    }

    public static String resolveHumanDescription(String key) {
        if (key == null || key.isBlank()) return "Working…";
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("email")) return "Sending Email…";
        if (lower.contains("whatsapp")) return "Sending WhatsApp…";
        if (lower.contains("pdf")) return "Generating PDF…";
        if (lower.contains("import")) return "Importing Data…";
        if (lower.contains("kpi")) return "Refreshing KPIs…";
        if (lower.contains("refresh") || lower.contains("reload")) return "Refreshing…";
        if (lower.contains("search") || lower.contains("lookup")) return "Searching Records…";
        if (lower.contains("bank")) return "Syncing Banking…";
        if (lower.contains("telemetry") || lower.contains("heartbeat")) return "Syncing Telemetry…";
        return "Working…";
    }

    private static void notifyTaskStateChanged() {
        try {
            if (Platform.isFxApplicationThread()) {
                updateTaskState();
            } else {
                Platform.runLater(UiTaskExecutor::updateTaskState);
            }
        } catch (Throwable ignored) {
            // JavaFX toolkit not initialized or shutting down
        }
    }

    private static void updateTaskState() {
        int count = activeTaskCount();
        ACTIVE_TASK_COUNT.set(count);
        BUSY.set(count > 0);
        if (count > 0 && !ACTIVE_TITLES.isEmpty()) {
            ACTIVE_DESCRIPTION.set(ACTIVE_TITLES.values().iterator().next());
        } else {
            ACTIVE_DESCRIPTION.set("Working…");
        }
    }

    private UiTaskExecutor() { }

    /**
     * Submit cancellable latest-result-wins work. Use only for reads, refreshes,
     * searches, previews and other work that is safe to supersede.
     */
    public static <T> void submitLatest(
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        submitLatestInternal(key, work, onSuccess, onFailure, null);
    }

    private static <T> void submitLatestInternal(
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure,
            Runnable onTerminalCleanup) {

        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(work, "work");

        cancel(key);
        long token = TASK_ID.incrementAndGet();
        READ_TOKENS.put(key, token);
        if (onTerminalCleanup != null) {
            READ_CLEANUPS.put(key, onTerminalCleanup);
        }
        java.util.concurrent.atomic.AtomicBoolean released = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable releaseOnce = () -> {
            if (onTerminalCleanup != null && released.compareAndSet(false, true)) {
                READ_CLEANUPS.remove(key, onTerminalCleanup);
                onTerminalCleanup.run();
            }
        };

        FutureTask<Void> task = new FutureTask<>(() -> {
            String operation = "background-read:" + key;
            PerformanceMonitor.start(operation);
            boolean handedToFx = false;
            try {
                T result = work.call();
                if (Thread.currentThread().isInterrupted()) {
                    logSkipped(key, token, "interrupted-after-work");
                    cleanupReadIfCurrent(key, token);
                    return null;
                }
                if (!isCurrentRead(key, token)) {
                    logSkipped(key, token, "superseded-before-apply");
                    return null;
                }

                PerformanceMonitor.event("background-apply-queued", key);
                handedToFx = true;
                Platform.runLater(() -> {
                    try {
                        applyReadSuccess(key, token, result, onSuccess, onFailure);
                    } finally {
                        releaseOnce.run();
                    }
                });
            } catch (Throwable error) {
                if (error instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    logSkipped(key, token, "interrupted");
                    cleanupReadIfCurrent(key, token);
                } else if (isCurrentRead(key, token)) {
                    handedToFx = true;
                    Platform.runLater(() -> {
                        try {
                            applyReadFailure(key, token, error, onFailure);
                        } finally {
                            releaseOnce.run();
                        }
                    });
                } else {
                    logSkipped(key, token, "superseded-after-failure");
                }
            } finally {
                if (!handedToFx) {
                    releaseOnce.run();
                }
                PerformanceMonitor.finish(operation);
            }
            return null;
        });

        ACTIVE_TITLES.put(key, resolveHumanDescription(key));
        ACTIVE_READS.put(key, task);
        notifyTaskStateChanged();
        try {
            READ_EXECUTOR.execute(task);
        } catch (RejectedExecutionException rejected) {
            ACTIVE_TITLES.remove(key);
            ACTIVE_READS.remove(key, task);
            cleanupReadIfCurrent(key, token);
            releaseOnce.run();
            notifyTaskStateChanged();
            notifyFailure(onFailure, rejected);
        }
    }

    /**
     * Submit non-cancellable side-effecting work. A second action with the same key
     * is rejected explicitly instead of cancelling, replacing or duplicating it.
     */
    public static <T> void submitAction(
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        submitReliable(key, work, onSuccess, onFailure, ACTION_EXECUTOR, "background-action:");
    }

    /**
     * Submit cancellable latest-result-wins work with a modal loading overlay attached to the given hostNode.
     * If hostNode is null, automatically attaches to the active screen content pane.
     */
    public static <T> void submitLatestWithOverlay(
            javafx.scene.Node hostNode,
            String message,
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        long overlayToken = LoadingOverlayHelper.acquire(hostNode, message);
        submitLatestInternal(key, work, onSuccess, onFailure,
                () -> LoadingOverlayHelper.release(hostNode, overlayToken));
    }

    /**
     * Submit cancellable latest-result-wins work with a modal loading overlay attached to the given rootPane.
     */
    public static <T> void submitLatestWithOverlay(
            javafx.scene.layout.Pane rootPane,
            String message,
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        submitLatestWithOverlay((javafx.scene.Node) rootPane, message, key, work, onSuccess, onFailure);
    }

    /**
     * Submit non-cancellable side-effecting work with a modal loading overlay attached to the given hostNode.
     * If hostNode is null, automatically attaches to the active screen content pane.
     */
    public static <T> void submitActionWithOverlay(
            javafx.scene.Node hostNode,
            String message,
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        long overlayToken = LoadingOverlayHelper.acquire(hostNode, message);
        java.util.concurrent.atomic.AtomicBoolean released = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable releaseOverlay = () -> {
            if (released.compareAndSet(false, true)) {
                LoadingOverlayHelper.release(hostNode, overlayToken);
            }
        };
        submitReliableInternal(key, work, onSuccess, onFailure, ACTION_EXECUTOR, "background-action:", releaseOverlay);
    }

    /**
     * Submit non-cancellable side-effecting work with a modal loading overlay attached to the given rootPane.
     */
    public static <T> void submitActionWithOverlay(
            javafx.scene.layout.Pane rootPane,
            String message,
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        submitActionWithOverlay((javafx.scene.Node) rootPane, message, key, work, onSuccess, onFailure);
    }

    /**
     * Submit a reliable action to the single-worker financial/action queue. Use for
     * reconciliation/import/posting operations where client-side overlap is unsafe.
     */
    public static <T> void submitSerial(
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        submitReliable(key, work, onSuccess, onFailure, SERIAL_EXECUTOR, "background-serial:");
    }

    private static <T> void submitReliable(
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure,
            ThreadPoolExecutor executor,
            String operationPrefix) {
        submitReliableInternal(key, work, onSuccess, onFailure, executor, operationPrefix, null);
    }

    private static <T> void submitReliableInternal(
            String key,
            Callable<T> work,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure,
            ThreadPoolExecutor executor,
            String operationPrefix,
            Runnable onTerminalCleanup) {

        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(work, "work");

        FutureTask<Void> task = new FutureTask<>(() -> {
            String operation = operationPrefix + key;
            PerformanceMonitor.start(operation);
            boolean handedToFx = false;
            try {
                T result = work.call();
                handedToFx = true;
                Platform.runLater(() -> {
                    try {
                        applyActionSuccess(key, result, onSuccess, onFailure);
                    } finally {
                        if (onTerminalCleanup != null) onTerminalCleanup.run();
                    }
                });
            } catch (Throwable error) {
                handedToFx = true;
                Platform.runLater(() -> {
                    try {
                        applyActionFailure(key, error, onFailure);
                    } finally {
                        if (onTerminalCleanup != null) onTerminalCleanup.run();
                    }
                });
            } finally {
                if (!handedToFx && onTerminalCleanup != null) {
                    onTerminalCleanup.run();
                }
                PerformanceMonitor.finish(operation);
            }
            return null;
        });

        ACTIVE_TITLES.put(key, resolveHumanDescription(key));
        Future<?> existing = ACTIVE_ACTIONS.putIfAbsent(key, task);
        if (existing != null) {
            ACTIVE_TITLES.remove(key);
            if (onTerminalCleanup != null) onTerminalCleanup.run();
            notifyFailure(onFailure, new IllegalStateException("This action is already in progress."));
            return;
        }
        notifyTaskStateChanged();

        try {
            executor.execute(task);
        } catch (RejectedExecutionException rejected) {
            ACTIVE_TITLES.remove(key);
            ACTIVE_ACTIONS.remove(key, task);
            if (onTerminalCleanup != null) onTerminalCleanup.run();
            notifyTaskStateChanged();
            notifyFailure(onFailure, new RejectedExecutionException(
                    "The action queue is busy. The action was not submitted; please retry.", rejected));
        }
    }

    private static <T> void applyReadSuccess(
            String key,
            long token,
            T result,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {

        if (!isCurrentRead(key, token)) {
            logSkipped(key, token, "superseded-on-fx-thread");
            return;
        }

        long started = System.nanoTime();
        try {
            if (onSuccess != null) onSuccess.accept(result);
            long elapsed = (System.nanoTime() - started) / 1_000_000L;
            PerformanceMonitor.event("background-apply-success", key + " | " + elapsed + " ms");
        } catch (Throwable applyError) {
            PerformanceMonitor.event("background-apply-failed", key + " | " + safeMessage(applyError));
            invokeFailureHandler(key, onFailure, applyError);
        } finally {
            cleanupReadIfCurrent(key, token);
        }
    }

    private static void applyReadFailure(
            String key,
            long token,
            Throwable error,
            Consumer<Throwable> onFailure) {

        if (!isCurrentRead(key, token)) {
            logSkipped(key, token, "failure-superseded-on-fx-thread");
            return;
        }

        try {
            PerformanceMonitor.event("background-work-failed", key + " | " + safeMessage(error));
            if (!isPreAuthKey(key) && isAuthenticationFailure(error)) {
                DesktopLog.info("UiTaskExecutor", "SESSION_SUPERSEDED", key + " | Session expired or signed in from another computer: " + safeMessage(error));
                org.example.api.ApiSession.notifySessionRevoked("Your account was signed in from another computer.");
                logSkipped(key, token, "suppressed-after-session-revocation");
                return;
            }
            DesktopLog.error("UiTaskExecutor", "READ_FAILED", key + " | " + safeMessage(error), error);
            if (!isPreAuthKey(key) && !org.example.api.ApiSession.isEstablished()) {
                logSkipped(key, token, "suppressed-after-logout");
                return;
            }
            invokeFailureHandler(key, onFailure, error);
        } finally {
            cleanupReadIfCurrent(key, token);
        }
    }

    private static boolean isPreAuthKey(String key) {
        if (key == null) return false;
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("login-")
                || lower.startsWith("registration-")
                || lower.startsWith("register-")
                || lower.startsWith("password-reset-")
                || lower.startsWith("force-password-")
                || lower.contains("password");
    }

    private static boolean isAuthenticationFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof org.example.api.ApiSession.AuthenticationRequiredException) {
                return true;
            }
            String msg = current.getMessage();
            if (msg != null && (msg.contains("Please sign in again") || msg.contains("401"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static <T> void applyActionSuccess(
            String key,
            T result,
            Consumer<T> onSuccess,
            Consumer<Throwable> onFailure) {
        long started = System.nanoTime();
        try {
            if (onSuccess != null) onSuccess.accept(result);
            long elapsed = (System.nanoTime() - started) / 1_000_000L;
            PerformanceMonitor.event("background-action-apply-success", key + " | " + elapsed + " ms");
        } catch (Throwable applyError) {
            PerformanceMonitor.event("background-action-apply-failed", key + " | " + safeMessage(applyError));
            invokeFailureHandler(key, onFailure, applyError);
        } finally {
            ACTIVE_TITLES.remove(key);
            ACTIVE_ACTIONS.remove(key);
            notifyTaskStateChanged();
        }
    }

    private static void applyActionFailure(
            String key,
            Throwable error,
            Consumer<Throwable> onFailure) {
        try {
            PerformanceMonitor.event("background-action-failed", key + " | " + safeMessage(error));
            if (!isPreAuthKey(key) && (!org.example.api.ApiSession.isEstablished() || isAuthenticationFailure(error))) {
                DesktopLog.info("UiTaskExecutor", "SESSION_SUPERSEDED",
                        key + " | Session not established or expired: " + safeMessage(error));
                org.example.api.ApiSession.notifySessionRevoked("Your account was signed in from another computer.");
                return;
            }
            DesktopLog.error("UiTaskExecutor", "ACTION_FAILED", key + " | " + safeMessage(error), error);
            invokeFailureHandler(key, onFailure, error);
        } finally {
            ACTIVE_TITLES.remove(key);
            ACTIVE_ACTIONS.remove(key);
            notifyTaskStateChanged();
        }
    }

    private static void notifyFailure(Consumer<Throwable> onFailure, Throwable error) {
        if (onFailure == null) return;
        Platform.runLater(() -> invokeFailureHandler("executor", onFailure, error));
    }

    private static void invokeFailureHandler(String key, Consumer<Throwable> onFailure, Throwable error) {
        if (onFailure == null) return;
        try {
            onFailure.accept(error);
        } catch (Throwable failureHandlerError) {
            PerformanceMonitor.event("background-failure-handler-failed",
                    key + " | " + safeMessage(failureHandlerError));
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.isBlank() ? String.valueOf(error) : message;
    }

    private static void logSkipped(String key, long token, String reason) {
        PerformanceMonitor.event("background-apply-skipped",
                key + " | token=" + token + " | reason=" + reason);
    }

    private static boolean isCurrentRead(String key, long token) {
        return Long.valueOf(token).equals(READ_TOKENS.get(key));
    }

    private static void cleanupReadIfCurrent(String key, long token) {
        if (READ_TOKENS.remove(key, token)) {
            ACTIVE_TITLES.remove(key);
            ACTIVE_READS.remove(key);
            notifyTaskStateChanged();
        }
    }

    /** Cancel only latest-result-wins read work. Reliable actions are never cancelled here. */
    public static void cancel(String key) {
        READ_TOKENS.remove(key);
        ACTIVE_TITLES.remove(key);
        Runnable cleanup = READ_CLEANUPS.remove(key);
        Future<?> previous = ACTIVE_READS.remove(key);
        if (previous != null) {
            previous.cancel(true);
            notifyTaskStateChanged();
        }
        if (cleanup != null) {
            cleanup.run();
        }
    }

    /** Cancel only latest-result-wins reads matching the prefix. */
    public static void cancelPrefix(String prefix) {
        ACTIVE_READS.keySet().stream()
                .filter(key -> key.startsWith(prefix))
                .toList()
                .forEach(UiTaskExecutor::cancel);
    }

    /** Cancel all active and pending latest-result-wins read work (e.g. on logout). */
    public static void cancelAllReads() {
        READ_TOKENS.clear();
        for (Future<?> future : ACTIVE_READS.values()) {
            if (future != null) future.cancel(true);
        }
        ACTIVE_READS.clear();
        var cleanups = java.util.List.copyOf(READ_CLEANUPS.values());
        READ_CLEANUPS.clear();
        cleanups.forEach(Runnable::run);
        notifyTaskStateChanged();
    }

    public static boolean actionInProgress(String key) {
        return ACTIVE_ACTIONS.containsKey(key);
    }

    public static int activeTaskCount() {
        return ACTIVE_READS.size() + ACTIVE_ACTIONS.size();
    }

    public static int queuedTaskCount() {
        return READ_EXECUTOR.getQueue().size()
                + ACTION_EXECUTOR.getQueue().size()
                + SERIAL_EXECUTOR.getQueue().size();
    }
}
