package app.roadrage.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** The start screen: the way into the game, the pretend-traffic demo and the garage. */
public final class MainActivity extends Activity implements MenuView.Listener {
    private MenuView menu;
    private Sfx sfx;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.hideSystemBars(this);
        menu = new MenuView(this);
        menu.setListener(this);
        setContentView(menu);
        sfx = new Sfx(this);
    }

    @Override protected void onResume() {
        super.onResume();
        Ui.hideSystemBars(this);
        Collection c = new Collection(this);
        menu.setStats(c.bestScore(), c.total(), Sfx.isOn(this));
        menu.start();
    }

    @Override protected void onPause() {
        super.onPause();
        menu.stop();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        sfx.release();
    }

    @Override public void onPlay() {
        sfx.play(Sfx.TAP);
        startActivity(new Intent(this, GameActivity.class));
    }

    @Override public void onDemo() {
        sfx.play(Sfx.TAP);
        startActivity(new Intent(this, GameActivity.class).putExtra(GameActivity.EXTRA_DEMO, true));
    }

    @Override public void onGarage() {
        sfx.play(Sfx.TAP);
        startActivity(new Intent(this, CollectionActivity.class));
    }

    @Override public void onSoundToggled() {
        boolean on = !Sfx.isOn(this);
        Sfx.setOn(this, on);
        sfx.play(Sfx.TAP); // only heard when it was just turned on
        Collection c = new Collection(this);
        menu.setStats(c.bestScore(), c.total(), on);
    }
}
