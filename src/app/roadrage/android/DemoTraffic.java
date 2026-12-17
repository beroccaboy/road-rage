package app.roadrage.android;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import app.roadrage.core.Box;
import app.roadrage.core.CarColour;
import app.roadrage.core.Detection;

/**
 * Pretend traffic for trying the game without a road: cars of random colours drive across a
 * drawn road. They go through exactly the same tracking and rules as camera-spotted cars.
 */
final class DemoTraffic {
    static final class Car {
        float x, lane, speed, length;
        int kind;
        CarColour colour;
    }

    // Lanes as (vertical centre, car height) in normalised screen units, near lanes lower and bigger.
    static final float[][] LANES = {{0.42f, 0.10f}, {0.55f, 0.14f}, {0.72f, 0.20f}};

    final List<Car> cars = new ArrayList<>();
    /** Screen width over height; the view keeps this up to date. */
    volatile float screenAspect = 2.2f;
    private final Random random = new Random();
    private long lastMs = -1;
    private float spawnTimer;

    void step(long now) {
        float dt = lastMs < 0 ? 0f : Math.min(0.2f, (now - lastMs) / 1000f);
        lastMs = now;
        spawnTimer -= dt;
        if (spawnTimer <= 0 && cars.size() < 7) {
            spawn();
            spawnTimer = 0.5f + random.nextFloat() * 1.3f;
        }
        for (int i = cars.size() - 1; i >= 0; i--) {
            Car c = cars.get(i);
            c.x += c.speed * dt;
            if (c.x > 1.3f || c.x < -0.3f) cars.remove(i);
        }
    }

    private void spawn() {
        Car c = new Car();
        int lane = random.nextInt(LANES.length);
        c.lane = lane;
        float h = LANES[lane][1];
        float k = random.nextFloat();
        c.kind = k < 0.33f ? Skin.SEDAN : k < 0.63f ? Skin.HATCH : k < 0.83f ? Skin.SUV : k < 0.95f ? Skin.VAN : Skin.BUS;
        // Positions are fractions of the screen, so allow for its shape to keep cars in proportion.
        c.length = h * Skin.aspectOf(c.kind) / screenAspect * (0.95f + random.nextFloat() * 0.1f);
        boolean leftToRight = lane != 0; // the far lane comes the other way
        float base = 0.10f + lane * 0.05f + random.nextFloat() * 0.06f;
        c.speed = leftToRight ? base : -base;
        c.x = leftToRight ? -c.length / 2f - 0.05f : 1f + c.length / 2f + 0.05f;
        // Wait if the lane's entry is still busy, so cars never drive through each other.
        for (Car o : cars) {
            if ((int) o.lane != lane) continue;
            float gap = Math.abs(o.x - c.x) - (o.length + c.length) / 2f;
            if (gap < 0.06f) return;
            // A faster car behind a slower one would catch up: match its speed.
            if (Math.abs(c.speed) > Math.abs(o.speed)) c.speed = o.speed;
        }
        c.colour = randomColour();
        cars.add(c);
    }

    /** Colours turn up in proportion to how common they are on real roads. */
    private CarColour randomColour() {
        CarColour[] all = CarColour.values();
        float total = 0f;
        for (CarColour c : all) total += 1f / c.basePoints;
        float r = random.nextFloat() * total;
        for (CarColour c : all) {
            r -= 1f / c.basePoints;
            if (r <= 0) return c;
        }
        return CarColour.WHITE;
    }

    static Box boxOf(Car c) {
        float[] lane = LANES[(int) c.lane];
        float h = lane[1];
        return new Box(c.x - c.length / 2f, lane[0] - h / 2f, c.x + c.length / 2f, lane[0] + h / 2f);
    }

    List<Detection> detections() {
        List<Detection> out = new ArrayList<>();
        for (Car c : cars) {
            Box b = boxOf(c);
            // Only report cars that are mostly on screen, like the camera would.
            if (b.left < -0.02f || b.right > 1.02f) continue;
            out.add(new Detection(b, 0.9f, c.colour));
        }
        return out;
    }
}
