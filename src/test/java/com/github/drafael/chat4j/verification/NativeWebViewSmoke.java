package com.github.drafael.chat4j.verification;

import ca.weblite.webview.swing.WebViewComponent;
import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.chat.conversation.ConversationActionListener;
import com.github.drafael.chat4j.chat.conversation.ConversationEntry;
import com.github.drafael.chat4j.chat.conversation.webview.jcef.JcefBrowserView;
import com.github.drafael.chat4j.chat.conversation.webview.system.SystemWebView;
import com.github.drafael.chat4j.chat.render.RenderMode;
import com.github.drafael.chat4j.chat.webview.WebViewEngine;
import com.github.drafael.chat4j.chat.webview.WebViewRuntimeStatus;
import com.github.drafael.chat4j.chat.webview.WebViewRuntimeStatusResolver;
import com.github.drafael.chat4j.chat.webview.WebViewSettings;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import com.github.drafael.chat4j.provider.api.Role;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/** Standalone native smoke check. Run from the app image created by scripts/run-native-webview-smoke.py. */
public final class NativeWebViewSmoke {
    private static final Duration TRANSCRIPT_TIMEOUT = Duration.ofSeconds(40);
    private static final Duration TEARDOWN_TIMEOUT = Duration.ofSeconds(20);

    private NativeWebViewSmoke() {
    }

    public static void main(String[] args) {
        try {
            WebViewEngine engine = run(args);
            if (engine == WebViewEngine.JCEF && SystemInfo.isMacOS) {
                // JCEF 17e805a destroys TempWindowMac on the EDT instead of AppKit (SIGTRAP).
                // Exit from the EDT after both clients close so the Maven hook cannot race
                // its queued native shutdown. This checks process exit, not CefApp termination.
                System.out.println("Exiting on the EDT without awaiting macOS CefApp termination");
                SwingUtilities.invokeLater(() -> System.exit(0));
            } else {
                System.exit(0);
            }
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }

    private static WebViewEngine run(String[] args) throws Exception {
        check(!GraphicsEnvironment.isHeadless(), "Native browser smoke test requires a graphical session");
        WebViewEngine engine = switch (args[0]) {
            case "system" -> WebViewEngine.SYSTEM;
            case "jcef" -> WebViewEngine.JCEF;
            default -> throw new IllegalArgumentException("Expected system or jcef");
        };
        Path workspace = Path.of(args[1]);
        System.setProperty("chat4j.jcef.installDir", workspace.resolve("jcef-bundle").toString());

        var settings = new SettingsRepository(workspace.resolve("settings.properties"));
        new WebViewSettings(settings).persistEngine(engine);
        WebViewRuntimeStatus status = new WebViewRuntimeStatusResolver(settings).resolve();
        check(status.configuredEngine() == engine && status.activeEngine() == engine,
                "Could not select " + engine.displayName() + ": " + status.fallbackReason());
        System.out.println("Selected " + engine.displayName() + " ("
                + (engine == WebViewEngine.SYSTEM ? status.swingWebViewMode() : status.jcefMode()) + ")");
        runWindow(engine, true);
        runWindow(engine, false);
        if (engine == WebViewEngine.JCEF && !SystemInfo.isMacOS) {
            // The Maven shutdown hook only requests disposal. Keep the EDT pumping until CEF exits.
            System.out.println("Shutting down JCEF");
            onEdt(() -> {
                CefApp.getInstance().dispose();
                return null;
            });
            awaitTeardown("JCEF termination", () -> CefApp.getState() == CefApp.CefAppState.TERMINATED);
        }
        Files.createFile(workspace.resolve("checks-complete"));
        System.out.println("PASS " + engine.displayName() + ": initial render, in-place update, Copy callback, disposal and reopen");
        return engine;
    }

    private static void runWindow(WebViewEngine engine, boolean checkUpdate) throws Exception {
        var actions = new Actions();
        Window window = onEdt(() -> open(engine, actions));
        try {
            renderAndCopy(window.view(), actions, "first", 7, false);
            if (checkUpdate) {
                renderAndCopy(window.view(), actions, "updated", 8, true);
            }
        } finally {
            CefClient client = onEdt(() -> {
                try {
                    return window.view().dispose().call();
                } finally {
                    window.frame().dispose();
                    check(!window.frame().isDisplayable(), "Smoke-test window is still displayable after disposal");
                }
            });
            if (client != null) {
                // CefClient removes the browser under its lock in onBeforeClose. An EDT flush alone
                // can return before that callback and race CefApp.dispose() against client cleanup.
                Method browsers = CefClient.class.getDeclaredMethod("getAllBrowser");
                browsers.setAccessible(true);
                awaitTeardown("JCEF browser close", () -> ((Object[]) browsers.invoke(client)).length == 0);
            }
            onEdt(() -> null);
        }
    }

    private static void awaitTeardown(String phase, Callable<Boolean> complete) throws Exception {
        long deadline = System.nanoTime() + TEARDOWN_TIMEOUT.toNanos();
        while (!onEdt(complete)) {
            check(System.nanoTime() < deadline, "Timed out waiting for " + phase);
            TimeUnit.MILLISECONDS.sleep(25);
        }
        System.out.println("Completed " + phase);
    }

    private static Window open(WebViewEngine engine, Actions actions) throws Exception {
        var frame = new JFrame("Chat4J native WebView smoke — " + engine.displayName());
        View view = engine == WebViewEngine.SYSTEM ? systemView(actions) : jcefView(actions);
        try {
            frame.setContentPane(view.component());
            frame.setSize(800, 600);
            frame.setVisible(true);
            return new Window(frame, view);
        } catch (RuntimeException | Error e) {
            try {
                view.dispose().call();
            } finally {
                frame.dispose();
            }
            throw e;
        }
    }

    private static View systemView(Actions actions) {
        var subject = new SystemWebView();
        subject.setActionListener(actions);
        var browser = (WebViewComponent) subject.component();
        return new View(browser, entry -> subject.setTranscript(List.of(entry), RenderMode.PREVIEW, false, false, false),
                browser::eval, () -> {
                    subject.dispose();
                    return null;
                }, "location.protocol === 'file:'");
    }

    private static View jcefView(Actions actions) throws ReflectiveOperationException {
        // The production component has no general-purpose script API. Use its native peer only to drive the test.
        Field browserField = JcefBrowserView.class.getDeclaredField("browser");
        browserField.setAccessible(true);
        var subject = new JcefBrowserView();
        subject.setActionListener(actions);
        return new View(subject.component(),
                entry -> subject.setTranscript(List.of(entry), RenderMode.PREVIEW, false, false, false),
                script -> runJcefScript(subject, browserField, script),
                () -> {
                    try {
                        CefBrowser browser = (CefBrowser) browserField.get(subject);
                        return browser == null ? null : browser.getClient();
                    } finally {
                        subject.dispose();
                    }
                },
                "location.hostname === 'chat4j.local' && typeof window.chat4jJcefQuery === 'function'"
        );
    }

    private static void runJcefScript(JcefBrowserView subject, Field browserField, String script) {
        try {
            CefBrowser browser = (CefBrowser) browserField.get(subject);
            if (browser != null) {
                browser.executeJavaScript(script, browser.getURL(), 0);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot drive the JCEF smoke-test browser", e);
        }
    }

    private static void renderAndCopy(View view, Actions actions, String marker, int index, boolean update) throws Exception {
        CompletableFuture<Integer> copy = actions.expectCopy();
        String label = "Smoke " + marker;
        ConversationEntry entry = ConversationEntry.message(Role.ASSISTANT, label + " with `inline_code`", index);
        onEdt(() -> {
            view.setTranscript().accept(entry);
            return null;
        });
        // Confirm the real document rendered, then exercise the app's existing Copy button and callback bridge.
        String script = """
                (() => {
                    const row = document.querySelector('.row[data-message-index="%1$d"]');
                    const button = row?.querySelector('button[data-action="copy"]');
                    if (!button || typeof window.chat4jTranscriptAction !== 'function'
                        || !row.innerText.includes('%2$s') || row.getBoundingClientRect().height <= 0
                        || row.querySelector('code')?.textContent !== 'inline_code' || !(%3$s)
                        || (%4$s && window.chat4jNativeSmokeMessage !== 7)
                        || window.chat4jNativeSmokeMessage === %1$d) {
                        return;
                    }
                    window.chat4jNativeSmokeMessage = %1$d;
                    button.click();
                })();
                """.formatted(index, label, view.documentCheck(), update);
        long deadline = System.nanoTime() + TRANSCRIPT_TIMEOUT.toNanos();
        do {
            onEdt(() -> {
                view.execute().accept(script);
                return null;
            });
            try {
                check(copy.get(200, TimeUnit.MILLISECONDS) == index, "Copy callback used the wrong message index");
                System.out.println("Rendered and copied message " + index + (update ? " without a reload" : ""));
                return;
            } catch (TimeoutException ignored) {
                // Native page and bridge readiness are asynchronous and have no shared notification API.
            }
        } while (System.nanoTime() < deadline);
        throw new AssertionError("No Copy callback for " + marker + " transcript (message " + index + ")");
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        SwingUtilities.invokeLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record Window(JFrame frame, View view) {
    }

    private record View(JComponent component, Consumer<ConversationEntry> setTranscript, Consumer<String> execute,
                        Callable<CefClient> dispose, String documentCheck) {
    }

    private static final class Actions implements ConversationActionListener {
        private volatile CompletableFuture<Integer> expectedCopy;

        CompletableFuture<Integer> expectCopy() {
            var copy = new CompletableFuture<Integer>();
            expectedCopy = copy;
            return copy;
        }

        @Override
        public void handle(String action, int messageIndex, String text) {
            CompletableFuture<Integer> copy = expectedCopy;
            if (copy != null && "copy".equals(action)) {
                copy.complete(messageIndex);
            }
        }
    }
}
