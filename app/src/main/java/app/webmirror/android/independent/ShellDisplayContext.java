package app.webmirror.android.independent;

import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.annotation.TargetApi;

/** Shell attribution for the privileged DisplayManager only, never the ordinary application context.
 * getOpPackageName is hidden on some SDKs; the Java method intentionally has no @Override annotation.
 */
public final class ShellDisplayContext extends ContextWrapper {
    public ShellDisplayContext(Context system) { super(system); }
    @Override public String getPackageName() { return "com.android.shell"; }
    public String getOpPackageName() { return "com.android.shell"; }
    // Instantiated only by the shell helper, which independently enforces Android 14+.
    @TargetApi(31)
    @Override public AttributionSource getAttributionSource() {
        return new AttributionSource.Builder(2000).setPackageName("com.android.shell").build();
    }
}
