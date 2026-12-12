package dev.flowlens.sample;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import java.util.Map;

/** Synthetic example of an untrusted destination loaded with auth headers. */
public final class AuthenticatedWebViewActivity extends Activity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WebView browser = new WebView(this);
        setContentView(browser);

        String destinationUrl = getIntent().getStringExtra("url");
        if (destinationUrl == null) {
            return;
        }
        Map<String, String> headers = AuthHeaders.forCurrentSession();
        browser.loadUrl(destinationUrl, headers);
    }
}
