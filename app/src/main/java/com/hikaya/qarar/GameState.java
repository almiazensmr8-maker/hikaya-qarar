package com.hikaya.qarar;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * Mutable state of one playthrough + tiny SharedPreferences persistence.
 */
final class GameState {

    static final int START = 50;
    static final int SCREEN_TITLE = 0;
    static final int SCREEN_INTRO = 1;
    static final int SCREEN_DAY = 2;
    static final int SCREEN_OUTCOME = 3;
    static final int SCREEN_ENDING = 4;

    int adl = START, khaz = START, amma = START, wali = START;
    int day = 0;
    int introPage = 0;
    int screen = SCREEN_TITLE;
    int outcomeChoice = -1;
    boolean collapsed = false;
    String endingId = null;
    final Set<String> flags = new HashSet<>();

    private SharedPreferences prefs;

    private static final String KEY = "hikaya_qarar_v1";

    private SharedPreferences p() {
        return prefs;
    }

    void attach(Context ctx) {
        prefs = ctx.getApplicationContext().getSharedPreferences(KEY, Context.MODE_PRIVATE);
    }

    boolean hasSavedRun() {
        return p().getBoolean("hasSave", false);
    }

    /** Loads the saved run if any; otherwise returns a fresh state sitting on the title screen. */
    static GameState load(Context ctx) {
        GameState s = new GameState();
        s.attach(ctx);
        SharedPreferences pr = s.p();
        if (pr.getBoolean("hasSave", false)) {
            s.adl = pr.getInt("adl", START);
            s.khaz = pr.getInt("khaz", START);
            s.amma = pr.getInt("amma", START);
            s.wali = pr.getInt("wali", START);
            s.day = pr.getInt("day", 0);
            s.introPage = pr.getInt("introPage", 0);
            s.screen = pr.getInt("screen", SCREEN_TITLE);
            s.outcomeChoice = pr.getInt("outcomeChoice", -1);
            s.collapsed = pr.getBoolean("collapsed", false);
            s.endingId = pr.getString("endingId", null);
            s.flags.clear();
            s.flags.addAll(pr.getStringSet("flags", new HashSet<String>()));
        }
        return s;
    }

    void saveRun() {
        SharedPreferences.Editor e = p().edit();
        e.putBoolean("hasSave", true);
        e.putInt("adl", adl).putInt("khaz", khaz).putInt("amma", amma).putInt("wali", wali);
        e.putInt("day", day);
        e.putInt("introPage", introPage);
        e.putInt("screen", screen);
        e.putInt("outcomeChoice", outcomeChoice);
        e.putBoolean("collapsed", collapsed);
        e.putString("endingId", endingId);
        e.putStringSet("flags", new HashSet<>(flags));
        e.apply();
    }

    void clearRun() {
        p().edit().putBoolean("hasSave", false).apply();
    }

    void newRun() {
        adl = khaz = amma = wali = START;
        day = 0;
        introPage = 0;
        screen = SCREEN_INTRO;
        outcomeChoice = -1;
        collapsed = false;
        endingId = null;
        flags.clear();
        saveRun();
    }

    int meter(int i) {
        switch (i) {
            case Story.ADL: return adl;
            case Story.KHAZ: return khaz;
            case Story.AMMA: return amma;
            default: return wali;
        }
    }

    void setMeter(int i, int v) {
        v = Math.max(0, Math.min(100, v));
        switch (i) {
            case Story.ADL: adl = v; break;
            case Story.KHAZ: khaz = v; break;
            case Story.AMMA: amma = v; break;
            default: wali = v; break;
        }
    }

    /**
     * Applies a choice, moves to the outcome screen and returns the index of the
     * collapsed meter (0..3) or -1 if the city is still standing.
     */
    int applyChoice(int choiceIndex) {
        Story.Day d = Story.DAYS[day];
        Story.Choice c = d.choices[choiceIndex];
        outcomeChoice = choiceIndex;
        for (int i = 0; i < 4; i++) setMeter(i, meter(i) + c.delta[i]);
        if (c.flag != null) flags.add(c.flag);
        screen = SCREEN_OUTCOME;
        int broke = -1;
        for (int i = 0; i < 4; i++) {
            if (meter(i) <= 0) { broke = i; break; }
        }
        if (broke >= 0) {
            collapsed = true;
            endingId = Story.collapseEnding(broke).id;
        } else {
            collapsed = false;
            endingId = null;
        }
        saveRun();
        return broke;
    }

    boolean lastUnlockWasNew = false;

    /** Called from the outcome screen. Returns true if an ending screen is now shown. */
    boolean proceedFromOutcome() {
        lastUnlockWasNew = false;
        if (collapsed) {
            screen = SCREEN_ENDING;
            unlock(endingId);
            clearRun();
            return true;
        }
        if (day >= Story.DAYS.length - 1) {
            endingId = Story.finalEnding(this).id;
            screen = SCREEN_ENDING;
            unlock(endingId);
            clearRun();
            return true;
        }
        day++;
        outcomeChoice = -1;
        screen = SCREEN_DAY;
        saveRun();
        return false;
    }

    void goToTitle() {
        if (screen != SCREEN_ENDING) {
            // Keep the run resumable; only the screen position is forgotten.
            saveRun();
        }
    }

    // ---- Endings log (kept forever, even after new runs) ----

    void unlock(String id) {
        if (id == null) return;
        Set<String> u = new HashSet<>(p().getStringSet("unlocked", new HashSet<String>()));
        if (u.add(id)) lastUnlockWasNew = true;
        p().edit().putStringSet("unlocked", u).apply();
    }

    boolean isUnlocked(String id) {
        return p().getStringSet("unlocked", new HashSet<String>()).contains(id);
    }

    int unlockedCount() {
        return p().getStringSet("unlocked", new HashSet<String>()).size();
    }
}
