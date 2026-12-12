package dev.flowlens.sample;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Synthetic exported entry point for the authenticated WebView review fixture. */
public final class DeepLinkActivity extends Activity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri deepLink = getIntent().getData();
        if (deepLink == null) {
            finish();
            return;
        }

        String destinationUrl = deepLink.getQueryParameter("url");
        if (destinationUrl == null) {
            finish();
            return;
        }

        // The public route is a negative fixture: it loads the same untrusted URL
        // without the authenticated request headers used by the default route.
        Class<? extends Activity> destination = "public".equals(deepLink.getQueryParameter("mode"))
                ? PublicWebViewActivity.class
                : AuthenticatedWebViewActivity.class;
        Intent browserIntent = new Intent(this, destination);
        browserIntent.putExtra("url", destinationUrl);
        startActivity(browserIntent);
        finish();
    }
}
