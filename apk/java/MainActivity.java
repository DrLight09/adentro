package io.github.drlight09.adentro;

import android.os.Bundle;
import android.view.View;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle state) {
        registerPlugin(AdentroPlugin.class);
        super.onCreate(state);
        // Sin el estirón de Android al llegar al borde: movía toda la pantalla, barra inferior incluida.
        getBridge().getWebView().setOverScrollMode(View.OVER_SCROLL_NEVER);
        ((AdentroPlugin) getBridge().getPlugin("Adentro").getInstance()).attach();
    }
}
