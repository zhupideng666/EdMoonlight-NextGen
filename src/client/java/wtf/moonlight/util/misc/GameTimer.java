package wtf.moonlight.util.misc;

public final class GameTimer {
    private static volatile float speed = 1.0F;

    private GameTimer() {
    }

    public static void setSpeed(float speed) {
        GameTimer.speed = speed;
    }

    public static float getSpeed() {
        return speed;
    }
}
