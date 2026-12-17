package app.roadrage.android;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;

import app.roadrage.core.Badge;
import app.roadrage.core.CarColour;

/** The garage: every car caught so far, by colour, and every badge. */
public final class CollectionActivity extends Activity implements GarageView.Listener {
    private Sfx sfx;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.hideSystemBars(this);
        sfx = new Sfx(this);
        Collection c = new Collection(this);
        GarageView.Data d = new GarageView.Data();
        for (CarColour colour : CarColour.values()) d.counts[colour.ordinal()] = c.count(colour);
        for (Badge b : Badge.values()) d.badges[b.ordinal()] = c.hasBadge(b);
        d.total = c.total();
        d.best = c.bestScore();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF13233A, Skin.INK}));
        scroll.setFillViewport(true);
        GarageView garage = new GarageView(this);
        garage.setData(d);
        garage.setListener(this);
        scroll.addView(garage);
        Ui.padForSafeArea(scroll);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        Ui.hideSystemBars(this);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        sfx.release();
    }

    @Override public void onBack() {
        sfx.play(Sfx.TAP);
        finish();
    }
}
