package dev.flowlens.sample;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;

/** Negative exposure fixture: the URL is fixed to a trusted test-domain origin. */
public final class TrustedWebViewActivity extends Activity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WebView browser = new WebView(this);
        setContentView(browser);

        browser.loadUrl("https://trusted.example.test/account", AuthHeaders.forCurrentSession());
    }
}
