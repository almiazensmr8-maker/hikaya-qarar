package com.hikaya.qarar;

import android.app.Activity;
import android.os.Bundle;

public class MainActivity extends Activity implements GameView.Host {

    private GameView view;
    private GameState state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFF0E1822);
        getWindow().setNavigationBarColor(0xFF0E1822);
        state = GameState.load(this);
        view = new GameView(this, state, this);
        setContentView(view);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (state != null && state.hasSavedRun()) state.saveRun();
    }

    @Override
    public void onBackPressed() {
        if (view != null && view.handleBack()) return;
        super.onBackPressed();
    }

    @Override
    public void exitApp() {
        finish();
    }
}
