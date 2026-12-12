package com.tuk28lisboa.cruisealert;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Some websites refuse plain app downloads (HTTP 403) but open fine in a browser.
 * This loads the page in an invisible WebView (the phone's own Chrome engine),
 * waits for any "checking your browser" step to pass, and returns the page's HTML.
 * Must be called from a background thread.
 */
public class WebFetch {

    public static String get(final Context ctx, final String url, final long timeoutMs) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("background thread only");
        final String[] result = new String[1];
        final CountDownLatch done = new CountDownLatch(1);
        final Handler main = new Handler(Looper.getMainLooper());
        final WebView[] holder = new WebView[1];

        main.post(new Runnable() {
            @SuppressLint("SetJavaScriptEnabled")
            @Override public void run() {
                try {
                    final WebView w = new WebView(ctx.getApplicationContext());
                    holder[0] = w;
                    WebSettings s = w.getSettings();
                    s.setJavaScriptEnabled(true);
                    s.setDomStorageEnabled(true);
                    s.setLoadsImagesAutomatically(false);
                    s.setBlockNetworkImage(true);
                    final long start = System.currentTimeMillis();
                    w.setWebViewClient(new WebViewClient() {
                        boolean polling = false;
                        @Override public void onPageFinished(WebView view, String u) {
                            if (polling) return;
                            polling = true;
                            poll(view);
                        }
                        void poll(final WebView view) {
                            main.postDelayed(new Runnable() {
                                @Override public void run() {
                                    view.evaluateJavascript("document.documentElement.outerHTML", new ValueCallback<String>() {
                                        @Override public void onReceiveValue(String v) {
                                            String html = decode(v);
                                            String low = html.toLowerCase();
                                            boolean challenge = low.contains("just a moment") || low.contains("checking your browser")
                                                    || low.contains("cf-challenge") || low.contains("challenge-platform") && html.length() < 30000;
                                            if (!challenge && html.length() > 2000) {
                                                result[0] = html;
                                                done.countDown();
                                            } else if (System.currentTimeMillis() - start < timeoutMs - 3000) {
                                                poll(view);
                                            } else {
                                                result[0] = html;
                                                done.countDown();
                                            }
                                        }
                                    });
                                }
                            }, 2500);
                        }
                    });
                    w.loadUrl(url);
                } catch (Throwable t) {
                    done.countDown();
                }
            }
        });

        done.await(timeoutMs, TimeUnit.MILLISECONDS);
        main.post(new Runnable() {
            @Override public void run() {
                if (holder[0] != null) {
                    holder[0].stopLoading();
                    holder[0].destroy();
                }
            }
        });
        if (result[0] == null || result[0].length() < 500) throw new Exception("page didn't load");
        return result[0];
    }

    /** evaluateJavascript gives back a JSON string literal */
    static String decode(String v) {
        if (v == null || v.equals("null")) return "";
        try {
            return new JSONArray("[" + v + "]").getString(0);
        } catch (Exception e) {
            return v;
        }
    }

    /** Plain download first; if the site blocks it, use the invisible browser. */
    public static String smart(Context ctx, String url) throws Exception {
        try {
            return Http.get(url);
        } catch (java.io.IOException e) {
            if (ctx == null) throw e;
            return get(ctx, url, 45000);
        }
    }
}
