package dev.flowlens.sample;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;

/** Negative auth-header fixture: an external URL is loaded without request headers. */
public final class PublicWebViewActivity extends Activity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WebView browser = new WebView(this);
        setContentView(browser);

        String externalUrl = getIntent().getStringExtra("url");
        if (externalUrl != null) {
            browser.loadUrl(externalUrl);
        }
    }
}
