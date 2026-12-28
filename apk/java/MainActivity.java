package io.github.drlight09.adentro;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity implements NativeShell.Host {
    private NativeShell shell;
    private OnBackPressedCallback back;

    @Override
    public void onCreate(Bundle state) {
        registerPlugin(AdentroPlugin.class);
        super.onCreate(state);
        ((AdentroPlugin) getBridge().getPlugin("Adentro").getInstance()).attach();
        // Sin el estirón de Android al llegar al borde.
        getBridge().getWebView().setOverScrollMode(View.OVER_SCROLL_NEVER);
        getBridge().getWebView().setVerticalScrollBarEnabled(false);
        back = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() { shell.back(); }
        };
        getOnBackPressedDispatcher().addCallback(this, back);
        shell = new NativeShell(this, this);
        String action = getIntent().getAction();
        shell.show(Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action) ? "web" : "gallery");
    }

    @Override
    public void onResume() {
        super.onResume();
        if (shell != null) shell.resume();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String action = intent.getAction();
        if (shell != null && (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action))) shell.show("web");
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 71) shell.refresh();
    }

    @Override
    public void web(String id, Runnable ready) {
        getBridge().getWebView().evaluateJavascript("(()=>{const open={projects:'dialog.pj-dlg[open]',settings:'dialog.cfg-screen[open]'}['" + id + "'];"
            + "if(open&&document.querySelector(open))return;window.Visor.router.closeFrom(5);"
            + "[...document.querySelectorAll('dialog[open]')].reverse().forEach(d=>d.close());"
            + "document.querySelector('.appnav [data-id=\"" + id + "\"]')?.click()})()", r -> ready.run());
    }

    @Override
    public void js(String code) { getBridge().getWebView().evaluateJavascript(code, null); }

    void projects(org.json.JSONObject data) { runOnUiThread(() -> shell.projects(data)); }

    void settings(org.json.JSONObject data) { runOnUiThread(() -> shell.settings(data)); }

    @Override
    public void canBack(boolean yes) { back.setEnabled(yes); }

    void offer(org.json.JSONObject data) { runOnUiThread(() -> shell.offer(data)); }
    void immersive(boolean on) { runOnUiThread(() -> shell.immersive(on)); }

    @Override
    public void openInTools(Uri uri, String mime) {
        web("home", () -> {});
        onNewIntent(new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri));
    }

    @Override
    public void insetBottom(int px) {
        View parent = (View) getBridge().getWebView().getParent();
        ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) parent.getLayoutParams();
        if (p.bottomMargin != px) { p.bottomMargin = px; parent.post(() -> parent.setLayoutParams(p)); }
    }

    @Override
    public void nativeShown(String tab) { back.setEnabled(tab.equals("settings")); }
}
